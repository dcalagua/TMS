"""Tenant guard for the Grupo Valle Norte seed SQL before it is sent to a SHARED database (QAS).

Two lines of defence, both fail closed:

1. `check(text)` - a static scan, statement by statement (DO bodies included), BEFORE anything is executed.
   It refuses what could touch another tenant or the schema:
     * DDL of any kind (CREATE/ALTER/DROP/TRUNCATE/GRANT/COMMENT/...), except a function in `pg_temp` and a
       TEMP table - both die with the session and touch no application object;
     * UPDATE / DELETE without a Valle Norte predicate in a top-level conjunct of their WHERE (the company or
       organisation code, `company_id = v_company` inside a DO block, the id of a row the same block created,
       or - for `tms.app_user` only - an e-mail list made solely of the demo's `.example` addresses), or with an
       OR at the top of the WHERE, or that move a row to another tenant (SET company_id / organization_id);
     * INSERTs into a tenant table that carry no Valle Norte anchor; INSERTs into a global catalogue
       (organization, app_user, role, permission...) without `ON CONFLICT ... DO NOTHING`; an upsert
       (`DO UPDATE`) whose conflict target does not include company_id;
     * any write to `flyway_schema_history` or outside the `tms` schema; dynamic SQL (EXECUTE), procedures
       (CALL), COPY, SET/RESET, SAVEPOINT, exception blocks, server-side file and session functions,
       schema-qualified function calls other than pg_temp/pg_catalog; psql meta-commands other than
       \\if \\elif \\else \\endif \\echo \\qecho \\gset; psql variables other than `anchor`;
     * a write outside a BEGIN ... COMMIT block (the runtime check below needs the transaction).

2. `instrument(text)` - puts `VERIFY_BLOCK` right before every top-level COMMIT. Inside the very transaction
   that wrote them, it looks at every row whose xmin is this transaction and refuses (RAISE -> ON_ERROR_STOP ->
   nothing is committed) any that belongs to another company or organisation, any written app_user that is not a
   demo address, and any row written in a table it cannot attribute to Valle Norte.

The static scan is a parser of the SQL the seeds actually use, not of all of PostgreSQL: whatever it does not
understand it refuses. The runtime check is what makes a clever statement that fools the scan harmless.
"""
import re
from dataclasses import dataclass, field

ANCHOR = "QAS-VALLE-NORTE"
DEMO_DOMAINS = ("vallenorte.example", "transportesrimac.example", "logisticaandina.example",
                "cargaexpressnorte.example", "clientes.vallenorte.example")
# Tables shared by every tenant: an INSERT into one must be `ON CONFLICT ... DO NOTHING` (never overwrite).
GLOBAL_TABLES = {"organization", "app_user", "role", "permission", "role_permission", "app_user_preference",
                 "platform_tenant", "commercial_entitlement", "country", "currency"}
FORBIDDEN_SCHEMAS = {"auth", "storage", "public", "extensions", "pg_catalog", "information_schema", "cron", "vault",
                     "net", "realtime", "supabase_migrations", "supabase_functions", "graphql", "graphql_public",
                     "pgsodium", "pgbouncer"}
FORBIDDEN_TABLES = {"flyway_schema_history"}
ALLOWED_META = {"if", "elif", "else", "endif", "echo", "qecho", "gset"}
ALLOWED_PSQL_VARS = {"anchor", "?anchor"}
DENIED_STATEMENTS = {"ALTER", "DROP", "TRUNCATE", "GRANT", "REVOKE", "COMMENT", "REINDEX", "VACUUM", "CLUSTER",
                     "REFRESH", "SECURITY", "IMPORT", "CALL", "COPY", "SET", "RESET", "LOCK", "PREPARE", "EXECUTE",
                     "DEALLOCATE", "SAVEPOINT", "RELEASE", "MERGE", "LISTEN", "NOTIFY", "UNLISTEN", "LOAD",
                     "DISCARD", "ANALYZE", "CHECKPOINT", "REASSIGN", "DECLARE", "FETCH", "MOVE", "CLOSE"}
DENIED_FUNCTIONS = {"pg_terminate_backend", "pg_cancel_backend", "pg_reload_conf", "pg_read_file",
                    "pg_read_binary_file", "pg_ls_dir", "pg_stat_file", "lo_import", "lo_export", "lo_unlink",
                    "lo_create", "lo_put", "dblink", "dblink_exec", "dblink_connect", "setval", "pg_switch_wal",
                    "pg_rotate_logfile", "pg_drop_replication_slot", "pg_create_logical_replication_slot",
                    "query_to_xml", "query_to_xml_and_xmlschema", "cursor_to_xml", "table_to_xml",
                    "database_to_xml", "schema_to_xml", "pg_advisory_lock", "pg_notify", "http_get", "http_post",
                    "http", "pg_file_write", "pg_logical_emit_message", "pg_promote", "pg_sleep"}
TX_START = {"BEGIN", "START"}
TX_END = {"COMMIT", "END", "ROLLBACK", "ABORT"}


class GuardRefusal(Exception):
    pass


@dataclass
class Statement:
    sql: str                 # comments removed, strings kept
    masked: str              # comments removed, every literal replaced by '?' and dollar bodies by $BODY$
    literals: list = field(default_factory=list)
    bodies: list = field(default_factory=list)   # dollar-quoted bodies, in order
    meta: str = None         # a psql meta-command instead of SQL
    line: int = 0


@dataclass
class Verdict:
    line: int
    summary: str
    ok: bool
    reason: str = ""


# --- lexer --------------------------------------------------------------------------------------------------

def split(text):
    """Splits a psql script into statements and meta-commands, aware of comments, quotes and dollar quotes."""
    out, i, n = [], 0, len(text)
    sql, masked, literals, bodies = [], [], [], []
    line, start_line = 1, 1
    at_line_start = True

    def flush(meta=None):
        nonlocal sql, masked, literals, bodies, start_line
        s = "".join(sql).strip()
        if s or meta is not None:
            out.append(Statement(s, "".join(masked).strip(), literals, bodies, None, start_line))
        if meta is not None:
            out.append(Statement("", "", [], [], meta, line))
        sql, masked, literals, bodies = [], [], [], []

    while i < n:
        ch = text[i]
        if not "".join(sql).strip():
            start_line = line
        if ch == "\n":
            line += 1
            at_line_start = True
            sql.append(ch)
            masked.append(ch)
            i += 1
            continue
        if text.startswith("--", i):
            j = text.find("\n", i)
            i = n if j < 0 else j
            continue
        if text.startswith("/*", i):
            depth, j = 1, i + 2
            while j < n and depth:
                if text.startswith("/*", j):
                    depth, j = depth + 1, j + 2
                elif text.startswith("*/", j):
                    depth, j = depth - 1, j + 2
                else:
                    if text[j] == "\n":
                        line += 1
                    j += 1
            if depth:
                raise GuardRefusal(f"line {line}: unterminated block comment")
            sql.append(" ")
            masked.append(" ")
            i = j
            continue
        if ch == "\\":
            j = text.find("\n", i)
            j = n if j < 0 else j
            command = text[i + 1:j].strip()
            name = re.match(r"[A-Za-z?!]*", command).group(0).lower()
            flush(meta=name + ((" " + command[len(name):].strip()) if command[len(name):].strip() else ""))
            i = j
            continue
        if ch == "'" or (ch in "eE" and i + 1 < n and text[i + 1] == "'" and not _ident_char(text, i - 1)):
            escaped = ch in "eE"
            j = i + (2 if escaped else 1)
            value = []
            while True:
                if j >= n:
                    raise GuardRefusal(f"line {line}: unterminated string")
                c = text[j]
                if escaped and c == "\\":
                    value.append(text[j:j + 2])
                    j += 2
                    continue
                if c == "'":
                    if j + 1 < n and text[j + 1] == "'":
                        value.append("'")
                        j += 2
                        continue
                    break
                if c == "\n":
                    line += 1
                value.append(c)
                j += 1
            literals.append("".join(value))
            sql.append(text[i:j + 1])
            masked.append("'?'")
            i = j + 1
            at_line_start = False
            continue
        if ch == '"':
            j = text.find('"', i + 1)
            if j < 0:
                raise GuardRefusal(f"line {line}: unterminated quoted identifier")
            sql.append(text[i:j + 1])
            masked.append(text[i:j + 1])
            line += text.count("\n", i, j)
            i = j + 1
            continue
        if ch == "$":
            m = re.match(r"\$([A-Za-z_][A-Za-z0-9_]*)?\$", text[i:])
            if m and not _ident_char(text, i - 1):
                tag = m.group(0)
                j = text.find(tag, i + len(tag))
                if j < 0:
                    raise GuardRefusal(f"line {line}: unterminated dollar quote {tag}")
                body = text[i + len(tag):j]
                bodies.append(body)
                sql.append(text[i:j + len(tag)])
                masked.append(" $BODY$ ")
                line += body.count("\n")
                i = j + len(tag)
                continue
        if ch == ";":
            flush()
            i += 1
            continue
        sql.append(ch)
        masked.append(ch)
        at_line_start = False
        i += 1
    flush()
    return [s for s in out if s.sql or s.meta is not None]


def _ident_char(text, i):
    return i >= 0 and (text[i].isalnum() or text[i] == "_")


def _split_plain(body):
    """Splits a PL/pgSQL body on semicolons (quotes respected); returns masked chunks and their literals."""
    chunks = []
    for st in split(body.replace("\\", " ")):
        if st.meta is None:
            chunks.append(st)
    return chunks


# --- helpers ------------------------------------------------------------------------------------------------

def _words(masked):
    return re.findall(r"[A-Za-z_][A-Za-z0-9_$]*", masked)


def _top_level(text, keyword_regex):
    """Positions of a regex at parenthesis depth 0."""
    depth, hits = 0, []
    for m in re.finditer(r"\(|\)|" + keyword_regex, text, re.I):
        if m.group(0) == "(":
            depth += 1
        elif m.group(0) == ")":
            depth -= 1
        elif depth == 0:
            hits.append(m)
    return hits


def _where_clause(masked):
    hits = _top_level(masked, r"\bWHERE\b")
    if not hits:
        return None
    rest = masked[hits[-1].end():]
    end = _top_level(rest, r"\bRETURNING\b")
    return rest[:end[0].start()] if end else rest


def _conjuncts(clause):
    if _top_level(clause, r"\bOR\b"):
        return None
    parts, last = [], 0
    for m in _top_level(clause, r"\bAND\b"):
        parts.append(clause[last:m.start()])
        last = m.end()
    parts.append(clause[last:])
    return [p.strip() for p in parts]


def _anchor_index(statement):
    return [k for k, value in enumerate(statement.literals) if value == ANCHOR]


def _masked_with_anchor(statement):
    """The masked text with the anchor literal put back as 'QAS-VALLE-NORTE' (and only it)."""
    out, k = [], 0
    for piece in re.split(r"('\?')", statement.masked):
        if piece == "'?'":
            out.append("'" + ANCHOR + "'" if k < len(statement.literals) and statement.literals[k] == ANCHOR
                       else "'?'")
            k += 1
        else:
            out.append(piece)
    return "".join(out)


ANCHOR_EQ = re.compile(r"\b(?:\w+\.)?code\s*=\s*'" + re.escape(ANCHOR) + r"'", re.I)


def _anchored_positively(text):
    """True when the anchor appears as `code = 'QAS-VALLE-NORTE'` inside a clause without OR / NOT / <>."""
    for m in ANCHOR_EQ.finditer(text):
        # the clause around it: from the last clause keyword before it (same depth) to the next one after it
        depth, left = 0, 0
        for k in range(m.start() - 1, -1, -1):
            c = text[k]
            if c == ")":
                depth += 1
            elif c == "(":
                if depth == 0:
                    left = k + 1
                    break
                depth -= 1
        segment_text = text[left:]
        depth, right = 0, len(segment_text)
        for k, c in enumerate(segment_text):
            if c == "(":
                depth += 1
            elif c == ")":
                if depth == 0:
                    right = k
                    break
                depth -= 1
        scope = segment_text[:right]
        local = m.start() - left
        pieces = re.split(r"\b(?:WHERE|ON|JOIN|FROM|GROUP|ORDER|HAVING|LIMIT|SELECT|UNION|CROSS|LEFT|RIGHT|INNER|"
                          r"FULL|RETURNING|SET|VALUES)\b", scope, flags=re.I)
        offset = 0
        for piece in pieces:
            idx = scope.find(piece, offset)
            if idx <= local < idx + len(piece):
                if not re.search(r"\bOR\b|\bNOT\b|<>|!=|\bDISTINCT\b", _depth0(piece), re.I):
                    return True
                break
            offset = idx + len(piece)
    return False


def _depth0(text):
    out, depth = [], 0
    for c in text:
        if c == "(":
            depth += 1
        elif c == ")":
            depth -= 1
        elif depth == 0:
            out.append(c)
    return "".join(out)


def _demo_email(value):
    value = value.lower()
    return "@" in value and value.rsplit("@", 1)[1] in DEMO_DOMAINS


def _target(masked, verb):
    pattern = {"INSERT": r"\bINSERT\s+INTO\s+(ONLY\s+)?([\w\"]+(?:\.[\w\"]+)?)",
               "UPDATE": r"\bUPDATE\s+(ONLY\s+)?([\w\"]+(?:\.[\w\"]+)?)",
               "DELETE": r"\bDELETE\s+FROM\s+(ONLY\s+)?([\w\"]+(?:\.[\w\"]+)?)"}[verb]
    m = re.search(pattern, masked, re.I)
    if not m:
        raise GuardRefusal(f"{verb}: target table not recognised")
    name = m.group(2).replace('"', "").lower()
    if "." not in name:
        raise GuardRefusal(f"{verb} {name}: the table must be schema-qualified (tms.{name})")
    schema, table = name.split(".", 1)
    if table in FORBIDDEN_TABLES:
        raise GuardRefusal(f"{verb} {name}: writes to the migration history are refused")
    if schema != "tms" or schema in FORBIDDEN_SCHEMAS:
        raise GuardRefusal(f"{verb} {name}: only the application schema `tms` may be written")
    return table


def _common_refusals(statement, texts):
    for text in texts:
        for fn in re.findall(r"\b([A-Za-z_]\w*)\s*\(", text):
            if fn.lower() in DENIED_FUNCTIONS:
                raise GuardRefusal(f"function {fn}() is refused")
        for schema, fn in re.findall(r"(?<!INTO\s)(?<!FROM\s)(?<!JOIN\s)(?<!UPDATE\s)(?<!TABLE\s)(?<!ONLY\s)"
                                     r"\b([A-Za-z_]\w*)\.([A-Za-z_]\w*)\s*\(", text):
            context = text[:text.find(f"{schema}.{fn}")].rstrip().split()
            previous = context[-1].upper() if context else ""
            if previous in ("INTO", "FROM", "JOIN", "UPDATE", "TABLE", "ONLY", "FUNCTION"):
                continue
            if schema.lower() not in ("pg_temp", "pg_catalog"):
                raise GuardRefusal(f"call to {schema}.{fn}() is refused (only built-ins and pg_temp functions)")
        if re.search(r"\bset_config\s*\(", text, re.I):
            for m in re.finditer(r"\bset_config\s*\(\s*'\?'", text, re.I):
                pass
    for k, value in enumerate(statement.literals):
        pass
    for m in re.finditer(r"\bset_config\s*\(", statement.sql, re.I):
        if not re.match(r"\s*'vn\.[a-z_]+'", statement.sql[m.end():]):
            raise GuardRefusal("set_config() is allowed only for the seed's own `vn.*` settings")


def _psql_vars(statement):
    for m in re.finditer(r"(?<![:\w]):'\?'", statement.masked):
        index = statement.masked[:m.start()].count("'?'")
        if statement.literals[index].lower() not in ALLOWED_PSQL_VARS:
            raise GuardRefusal(f"psql variable :'{statement.literals[index]}' is refused (only :'anchor')")
    for m in re.finditer(r"(?<![:\w]):(?![:='])(\{\??|\")?([A-Za-z_?][\w]*)", statement.masked):
        name = m.group(2)
        if (m.group(1) or "").startswith("{"):
            name = "?" + name if m.group(1) == "{?" else name
        if name.lower() not in ALLOWED_PSQL_VARS:
            raise GuardRefusal(f"psql variable :{name} is refused (only :anchor)")


# --- statement rules ----------------------------------------------------------------------------------------

class Scan:
    def __init__(self):
        self.verdicts = []
        self.in_tx = False
        self.temp_tenant = set()

    def add(self, st, summary, ok=True, reason=""):
        self.verdicts.append(Verdict(st.line, summary, ok, reason))

    def statement(self, st):
        if st.meta is not None:
            name = st.meta.split()[0] if st.meta.split() else ""
            if name not in ALLOWED_META:
                raise GuardRefusal(f"psql meta-command \\{name} is refused")
            return f"\\{name}"
        _psql_vars(st)
        words = [w.upper() for w in _words(st.masked)]
        if not words:
            return "(empty)"
        head = words[0]
        if head in TX_START:
            if head == "START" and words[1:2] != ["TRANSACTION"]:
                raise GuardRefusal(f"{head} is refused")
            self.in_tx = True
            return "BEGIN"
        if head in TX_END:
            if head in ("ROLLBACK", "ABORT") and "TO" in words:
                raise GuardRefusal("ROLLBACK TO SAVEPOINT is refused")
            self.in_tx = False
            return head
        if head in DENIED_STATEMENTS:
            raise GuardRefusal(f"{head} is refused (DDL, session or dynamic SQL)")
        _common_refusals(st, [st.masked])
        if re.search(r"\bEXECUTE\b|\bSAVEPOINT\b", st.masked, re.I):
            raise GuardRefusal("EXECUTE / SAVEPOINT are refused")
        if head == "CREATE":
            return self.create(st, words)
        if head == "DO":
            self.require_tx("DO")
            return self.do_block(st)
        if head in ("SELECT", "VALUES", "TABLE", "WITH", "INSERT", "UPDATE", "DELETE"):
            return self.dml(st, words)
        raise GuardRefusal(f"statement {head} is not understood by the guard")

    def require_tx(self, what):
        if not self.in_tx:
            raise GuardRefusal(f"{what} outside BEGIN ... COMMIT: every write must be verifiable before commit")

    def create(self, st, words):
        text = " ".join(words[:6])
        if re.match(r"CREATE (OR REPLACE )?FUNCTION PG_TEMP ", text):
            for body in st.bodies:
                if re.search(r"\b(INSERT|UPDATE|DELETE|MERGE|TRUNCATE|EXECUTE|COPY)\b", body, re.I):
                    raise GuardRefusal("a pg_temp function may only read")
            return "CREATE FUNCTION pg_temp (session-local)"
        m = re.match(r"CREATE (LOCAL )?(TEMP|TEMPORARY) TABLE (\w+)", " ".join(words[:6]))
        if m:
            rest = st.masked
            if re.search(r"\b(INSERT|UPDATE|DELETE|MERGE)\b", rest, re.I):
                raise GuardRefusal("CREATE TEMP TABLE ... AS may only read")
            if _anchored_positively(_masked_with_anchor(st)):
                self.temp_tenant.add(m.group(3).lower())
            return f"CREATE TEMP TABLE {m.group(3).lower()} (session-local)"
        raise GuardRefusal(f"DDL refused: {' '.join(words[:4])}")

    def dml(self, st, words):
        masked = st.masked
        # data-modifying CTEs: any INSERT/UPDATE/DELETE that is not the main statement
        verbs = [(m.group(1).upper(), m.start()) for m in
                 re.finditer(r"\b(INSERT\s+INTO|UPDATE|DELETE\s+FROM|MERGE\s+INTO)\b", masked, re.I)
                 if not re.search(r"\bDO\s*$", masked[:m.start()], re.I)
                 and not re.search(r"\bFOR\s*$|\bFOR\s+NO\s+KEY\s*$", masked[:m.start()], re.I)]
        if len(verbs) > 1:
            raise GuardRefusal("data-modifying CTEs or several writes in one statement are refused")
        if not verbs:
            if re.search(r"\bINTO\b", _depth0(masked), re.I):
                raise GuardRefusal("SELECT ... INTO creates a table: refused")
            return "SELECT (read-only)"
        verb = verbs[0][0].split()[0]
        self.require_tx(verb)
        if verb == "MERGE":
            raise GuardRefusal("MERGE is refused")
        table = _target(masked, verb)
        main = masked[verbs[0][1]:]
        anchored = _masked_with_anchor(st)
        if verb == "INSERT":
            return self.insert(st, table, main, anchored)
        return self.update_delete(st, verb, table, main, anchored)

    def insert(self, st, table, main, anchored, plpgsql_anchors=()):
        conflict = re.search(r"\bON\s+CONFLICT\b(.*)$", main, re.I | re.S)
        if table in GLOBAL_TABLES:
            if not conflict or not re.search(r"\bDO\s+NOTHING\b", conflict.group(1), re.I):
                raise GuardRefusal(f"INSERT into the global catalogue tms.{table} needs ON CONFLICT ... DO NOTHING")
            if table == "app_user":
                emails = [v for v in st.literals if "@" in v]
                if not emails or not all(_demo_email(v) for v in emails):
                    raise GuardRefusal("INSERT into tms.app_user: only the demo .example addresses are allowed")
            elif table == "organization":
                if ANCHOR not in st.literals:
                    raise GuardRefusal("INSERT into tms.organization: only the QAS-VALLE-NORTE organisation")
            else:
                raise GuardRefusal(f"INSERT into the global catalogue tms.{table} is refused")
            return f"INSERT tms.{table} (global, ON CONFLICT DO NOTHING)"
        if conflict and re.search(r"\bDO\s+UPDATE\b", conflict.group(1), re.I):
            target = re.match(r"\s*\(([^)]*)\)", conflict.group(1))
            if not target or "company_id" not in target.group(1).lower():
                raise GuardRefusal(f"INSERT tms.{table} ... DO UPDATE: the conflict target must include company_id")
        if _anchored_positively(anchored):
            return f"INSERT tms.{table} (anchored on {ANCHOR})"
        for temp in self.temp_tenant:
            if re.search(r"\bFROM\s+" + temp + r"\b|\bJOIN\s+" + temp + r"\b", st.masked, re.I):
                return f"INSERT tms.{table} (from {temp}, built on {ANCHOR})"
        for var in plpgsql_anchors:
            if re.search(r"\b" + var + r"\b", main, re.I):
                return f"INSERT tms.{table} (DO block, {var})"
        raise GuardRefusal(f"INSERT tms.{table} carries no {ANCHOR} predicate")

    def update_delete(self, st, verb, table, main, anchored, plpgsql_ids=()):
        if verb == "UPDATE" and re.search(r"\bSET\b.*\b(company_id|organization_id)\s*=", _where_split(main)[0],
                                          re.I | re.S):
            raise GuardRefusal(f"UPDATE tms.{table} may not move rows between tenants (SET company_id)")
        clause = _where_clause(_masked_with_anchor(st) if not plpgsql_ids else main)
        if clause is None:
            raise GuardRefusal(f"{verb} tms.{table} without WHERE")
        parts = _conjuncts(clause)
        if parts is None:
            raise GuardRefusal(f"{verb} tms.{table}: OR at the top of the WHERE is refused")
        for part in parts:
            if ANCHOR_EQ.search(part) and not re.search(r"\bOR\b|\bNOT\b|<>|!=", part, re.I):
                return f"{verb} tms.{table} (WHERE ... {ANCHOR})"
            if re.fullmatch(r"(?:\w+\.)?company_id\s*=\s*v_company", part, re.I):
                return f"{verb} tms.{table} (company_id = v_company)"
            m = re.fullmatch(r"(?:\w+\.)?id\s*=\s*(v_\w+)", part, re.I)
            if m and m.group(1).lower() in plpgsql_ids:
                return f"{verb} tms.{table} (row created by this block: {m.group(1)})"
            if table == "app_user" and re.fullmatch(r"(?:\w+\.)?email\s+IN\s*\(\s*('\?'\s*,?\s*)+\)", part, re.I):
                emails = [v for v in st.literals if "@" in v and "." in v]
                if emails and all(_demo_email(v) for v in emails):
                    return f"{verb} tms.app_user (demo e-mails only)"
        raise GuardRefusal(f"{verb} tms.{table}: no {ANCHOR} predicate in a top-level conjunct of its WHERE")

    def do_block(self, st):
        if len(st.bodies) != 1:
            raise GuardRefusal("DO: exactly one dollar-quoted body expected")
        body = st.bodies[0]
        if re.search(r"\bEXECUTE\b|\bSAVEPOINT\b|\bCOMMIT\b|\bROLLBACK\b|\bCALL\b|\bPERFORM\b", body, re.I):
            raise GuardRefusal("DO: EXECUTE / SAVEPOINT / COMMIT / CALL / PERFORM are refused")
        if re.search(r"(?<!RAISE\s)\bEXCEPTION\b", re.sub(r"RAISE\s+EXCEPTION", "RAISE_X", body, flags=re.I), re.I):
            raise GuardRefusal("DO: exception blocks are refused (subtransactions escape the runtime check)")
        chunks = _split_plain(body)
        binds = [c for c in chunks if re.search(r"\bINTO\s+v_company\b|\bv_company\s*:=", c.masked, re.I)]
        if len(binds) != 1 or not re.search(r"\bINTO\s+v_company\b", binds[0].masked, re.I) \
                or not _anchored_positively(_masked_with_anchor(binds[0])):
            raise GuardRefusal(f"DO: v_company must be bound exactly once, by `... WHERE code = '{ANCHOR}'`")
        anchors, created = ["v_company"], set()
        writes = 0
        for chunk in chunks:
            _common_refusals(chunk, [chunk.masked])
            for m in re.finditer(r"\b(INSERT\s+INTO|UPDATE|DELETE\s+FROM|MERGE|TRUNCATE)\b", chunk.masked, re.I):
                if re.search(r"\bDO\s*$|\bFOR\s*$", chunk.masked[:m.start()], re.I):
                    continue
                verb = m.group(1).split()[0].upper()
                if verb in ("MERGE", "TRUNCATE"):
                    raise GuardRefusal(f"DO: {verb} is refused")
                sub = chunk.masked[m.start():]
                table = _target(sub, verb)
                fake = Statement(chunk.sql, sub, chunk.literals, [], None, st.line)
                writes += 1
                if verb == "INSERT":
                    self.insert(fake, table, sub, _masked_with_anchor(fake), plpgsql_anchors=anchors)
                    r = re.search(r"\bRETURNING\s+id\s+INTO\s+(v_\w+)", sub, re.I)
                    if r and re.search(r"\bv_company\b", sub, re.I):
                        created.add(r.group(1).lower())
                        anchors.append(r.group(1).lower())
                else:
                    self.update_delete(fake, verb, table, sub, None, plpgsql_ids=created)
        return f"DO block ({writes} writes, all on v_company or rows it created)"


def _where_split(main):
    hits = _top_level(main, r"\bWHERE\b")
    return (main[:hits[-1].start()], main[hits[-1].start():]) if hits else (main, "")


def check(text):
    """Every statement's verdict; raises GuardRefusal (with the line) at the first refused one."""
    scan = Scan()
    for st in split(text):
        try:
            summary = scan.statement(st)
        except GuardRefusal as refusal:
            scan.add(st, (st.sql or st.meta or "")[:60].replace("\n", " "), False, str(refusal))
            raise GuardRefusal(f"line {st.line}: {refusal}") from None
        scan.add(st, summary)
    if scan.in_tx:
        raise GuardRefusal("the script ends inside an open transaction")
    return scan.verdicts


# --- runtime verification -----------------------------------------------------------------------------------

VERIFY_BLOCK = r"""
DO $vn_guard$
DECLARE
    v_company uuid;
    v_org     uuid;
    v_xid     text := (pg_current_xact_id()::text::bigint % 4294967296)::text;
    r         record;
    n         bigint;
BEGIN
    SELECT c.id, c.organization_id INTO v_company, v_org
    FROM tms.company c JOIN tms.organization o ON o.id = c.organization_id AND o.code = 'QAS-VALLE-NORTE'
    WHERE c.code = 'QAS-VALLE-NORTE';
    IF v_company IS NULL THEN
        RAISE EXCEPTION 'VN-GUARD: QAS-VALLE-NORTE does not exist after the seed';
    END IF;
    SELECT count(*) INTO n FROM tms.organization WHERE xmin::text = v_xid AND id <> v_org;
    IF n > 0 THEN RAISE EXCEPTION 'VN-GUARD: % other organisation(s) written', n; END IF;
    SELECT count(*) INTO n FROM tms.company WHERE xmin::text = v_xid AND id <> v_company;
    IF n > 0 THEN RAISE EXCEPTION 'VN-GUARD: % other company(ies) written', n; END IF;
    SELECT count(*) INTO n FROM tms.app_user WHERE xmin::text = v_xid
       AND split_part(lower(email), '@', 2) NOT IN ('vallenorte.example', 'transportesrimac.example',
           'logisticaandina.example', 'cargaexpressnorte.example', 'clientes.vallenorte.example');
    IF n > 0 THEN RAISE EXCEPTION 'VN-GUARD: % app_user(s) outside the demo written', n; END IF;
    FOR r IN
        SELECT t.relname,
               EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = t.oid AND a.attname = 'company_id'
                       AND NOT a.attisdropped) AS has_company,
               EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = t.oid AND a.attname = 'organization_id'
                       AND NOT a.attisdropped) AS has_org
        FROM pg_class t JOIN pg_namespace s ON s.oid = t.relnamespace
        WHERE s.nspname = 'tms' AND t.relkind = 'r' AND NOT t.relispartition
          AND t.relname NOT IN ('organization', 'company', 'app_user', 'flyway_schema_history')
    LOOP
        IF r.has_company AND r.has_org THEN
            EXECUTE format('SELECT count(*) FROM tms.%I WHERE xmin::text = $1 AND NOT (company_id IS NOT DISTINCT FROM $2'
                           ' OR (company_id IS NULL AND organization_id = $3))', r.relname)
                INTO n USING v_xid, v_company, v_org;
        ELSIF r.has_company THEN
            EXECUTE format('SELECT count(*) FROM tms.%I WHERE xmin::text = $1 AND company_id IS DISTINCT FROM $2',
                           r.relname) INTO n USING v_xid, v_company;
        ELSIF r.has_org THEN
            EXECUTE format('SELECT count(*) FROM tms.%I WHERE xmin::text = $1 AND organization_id IS DISTINCT FROM $2',
                           r.relname) INTO n USING v_xid, v_org;
        ELSE
            -- A child table: every row written must hang (by a single-column foreign key) from a row of this
            -- company; a written row of a table that hangs from nothing tenant-scoped is refused.
            n := NULL;
            DECLARE
                fk record;
                attributed boolean := false;
                q text := '';
            BEGIN
                FOR fk IN
                    SELECT ca.attname AS col, p.relname AS parent,
                           EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = p.oid AND a.attname = 'company_id'
                                   AND NOT a.attisdropped) AS p_company,
                           EXISTS (SELECT 1 FROM pg_attribute a WHERE a.attrelid = p.oid AND a.attname = 'organization_id'
                                   AND NOT a.attisdropped) AS p_org
                    FROM pg_constraint c JOIN pg_class p ON p.oid = c.confrelid
                    JOIN pg_attribute ca ON ca.attrelid = c.conrelid AND ca.attnum = c.conkey[1]
                    WHERE c.conrelid = (SELECT oid FROM pg_class WHERE relname = r.relname
                                        AND relnamespace = 'tms'::regnamespace)
                      AND c.contype = 'f' AND array_length(c.conkey, 1) = 1
                LOOP
                    IF fk.p_company AND fk.p_org THEN
                        q := q || format(' AND NOT EXISTS (SELECT 1 FROM tms.%I p WHERE p.id = x.%I AND (p.company_id = %L'
                                         ' OR (p.company_id IS NULL AND p.organization_id = %L)))',
                                         fk.parent, fk.col, v_company, v_org);
                        attributed := true;
                        EXIT;
                    ELSIF fk.p_company THEN
                        q := q || format(' AND NOT EXISTS (SELECT 1 FROM tms.%I p WHERE p.id = x.%I AND p.company_id = %L)',
                                         fk.parent, fk.col, v_company);
                        attributed := true;
                        EXIT;
                    ELSIF fk.p_org THEN
                        q := q || format(' AND NOT EXISTS (SELECT 1 FROM tms.%I p WHERE p.id = x.%I AND p.organization_id = %L)',
                                         fk.parent, fk.col, v_org);
                        attributed := true;
                        EXIT;
                    END IF;
                END LOOP;
                IF attributed THEN
                    EXECUTE format('SELECT count(*) FROM tms.%I x WHERE xmin::text = $1', r.relname) || q
                        INTO n USING v_xid;
                ELSE
                    EXECUTE format('SELECT count(*) FROM tms.%I WHERE xmin::text = $1', r.relname) INTO n USING v_xid;
                END IF;
            END;
        END IF;
        IF n > 0 THEN
            RAISE EXCEPTION 'VN-GUARD: % row(s) written in tms.% that are not Grupo Valle Norte''s', n, r.relname;
        END IF;
    END LOOP;
    RAISE NOTICE 'VN-GUARD: every row written in this transaction belongs to QAS-VALLE-NORTE';
END
$vn_guard$;
"""


def instrument(text):
    """The script with VERIFY_BLOCK inserted before every top-level COMMIT. Call only after check()."""
    out, last = [], 0
    for m in re.finditer(r"^COMMIT\s*;\s*$", text, re.M):
        out.append(text[last:m.start()])
        out.append(VERIFY_BLOCK.strip() + "\n")
        out.append(m.group(0))
        last = m.end()
    out.append(text[last:])
    result = "".join(out)
    commits = sum(1 for st in split(text) if st.meta is None and _words(st.masked)[:1]
                  and _words(st.masked)[0].upper() in ("COMMIT", "END"))
    if result.count("$vn_guard$") != 2 * commits:
        raise GuardRefusal("every COMMIT must stand on a line of its own so it can be verified")
    return result
