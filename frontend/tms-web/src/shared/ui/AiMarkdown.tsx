import { Fragment, type ReactNode } from "react";
import { Box, Table, TableBody, TableCell, TableHead, TableRow, Typography } from "@mui/material";

/**
 * Markdown mínimo para el texto que redacta la IA: párrafos, títulos, listas, tablas, **negrita**,
 * *cursiva* y `código`. Se pinta con elementos de React, nunca con `innerHTML`: el texto viene de un
 * modelo que leyó datos de terceros, y aquí no puede colarse HTML, un script ni un enlace (los
 * enlaces "Ver datos" los decide el servidor, aparte).
 */
export type MdBlock =
  | { kind: "heading"; text: string }
  | { kind: "paragraph"; text: string }
  | { kind: "list"; ordered: boolean; items: string[] }
  | { kind: "table"; header: string[]; rows: string[][] };

const TABLE_RULE = /^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$/;
const BULLET = /^\s*[-*•]\s+(.*)$/;
const NUMBERED = /^\s*\d+[.)]\s+(.*)$/;
const HEADING = /^\s*#{1,6}\s+(.*)$/;

function cells(line: string): string[] {
  return line.trim().replace(/^\|/, "").replace(/\|$/, "").split("|").map((cell) => cell.trim());
}

/** Parte el texto en bloques. Exportado para probarlo sin pintar. */
export function parseMarkdown(text: string): MdBlock[] {
  const lines = text.replace(/\r\n/g, "\n").split("\n");
  const blocks: MdBlock[] = [];
  let paragraph: string[] = [];
  const flush = () => {
    if (paragraph.length > 0) blocks.push({ kind: "paragraph", text: paragraph.join(" ") });
    paragraph = [];
  };

  for (let i = 0; i < lines.length; i++) {
    const line = lines[i];
    if (line.trim() === "") { flush(); continue; }

    const heading = HEADING.exec(line);
    if (heading) { flush(); blocks.push({ kind: "heading", text: heading[1].replace(/#+\s*$/, "") }); continue; }

    if (line.includes("|") && i + 1 < lines.length && TABLE_RULE.test(lines[i + 1])) {
      flush();
      const header = cells(line);
      const rows: string[][] = [];
      i += 2;
      while (i < lines.length && lines[i].includes("|") && lines[i].trim() !== "") {
        rows.push(cells(lines[i]));
        i++;
      }
      i--;
      blocks.push({ kind: "table", header, rows });
      continue;
    }

    const bullet = BULLET.exec(line);
    const numbered = bullet ? null : NUMBERED.exec(line);
    if (bullet || numbered) {
      flush();
      const ordered = numbered !== null;
      const items: string[] = [(bullet ?? numbered)![1]];
      while (i + 1 < lines.length) {
        const next = (ordered ? NUMBERED : BULLET).exec(lines[i + 1]);
        if (!next) break;
        items.push(next[1]);
        i++;
      }
      blocks.push({ kind: "list", ordered, items });
      continue;
    }

    paragraph.push(line.trim());
  }
  flush();
  return blocks;
}

/** **negrita**, *cursiva* y `código` dentro de una línea. */
export function inline(text: string): ReactNode[] {
  const out: ReactNode[] = [];
  const pattern = /(\*\*[^*]+\*\*|`[^`]+`|\*[^*\s][^*]*\*|_[^_\s][^_]*_)/g;
  let last = 0;
  let match: RegExpExecArray | null;
  let key = 0;
  while ((match = pattern.exec(text)) !== null) {
    if (match.index > last) out.push(text.slice(last, match.index));
    const token = match[0];
    if (token.startsWith("**")) out.push(<strong key={key++}>{token.slice(2, -2)}</strong>);
    else if (token.startsWith("`")) out.push(<Box component="code" key={key++} sx={{ fontFamily: "monospace", fontSize: "0.9em" }}>{token.slice(1, -1)}</Box>);
    else out.push(<em key={key++}>{token.slice(1, -1)}</em>);
    last = match.index + token.length;
  }
  if (last < text.length) out.push(text.slice(last));
  return out;
}

export function AiMarkdown({ text }: { text: string }) {
  const blocks = parseMarkdown(text);
  return (
    <Box sx={{ display: "grid", gap: 1, "& p": { m: 0 }, wordBreak: "break-word" }}>
      {blocks.map((block, index) => {
        switch (block.kind) {
          case "heading":
            return <Typography key={index} variant="subtitle2" sx={{ fontWeight: 700 }}>{inline(block.text)}</Typography>;
          case "paragraph":
            return <Typography key={index} variant="body2" component="p">{inline(block.text)}</Typography>;
          case "list":
            return (
              <Box key={index} component={block.ordered ? "ol" : "ul"} sx={{ m: 0, pl: 2.5, typography: "body2" }}>
                {block.items.map((item, itemIndex) => <li key={itemIndex}>{inline(item)}</li>)}
              </Box>
            );
          case "table":
            return (
              <Box key={index} sx={{ overflowX: "auto" }}>
                <Table size="small" sx={{ "& td, & th": { px: 1, py: 0.5, fontSize: 12.5 } }}>
                  <TableHead>
                    <TableRow>{block.header.map((cell, c) => <TableCell key={c} sx={{ fontWeight: 700 }}>{inline(cell)}</TableCell>)}</TableRow>
                  </TableHead>
                  <TableBody>
                    {block.rows.map((row, r) => (
                      <TableRow key={r}>{row.map((cell, c) => <TableCell key={c}>{inline(cell)}</TableCell>)}</TableRow>
                    ))}
                  </TableBody>
                </Table>
              </Box>
            );
          default:
            return <Fragment key={index} />;
        }
      })}
    </Box>
  );
}
