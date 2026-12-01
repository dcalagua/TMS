import { useMemo } from "react";
import { Autocomplete, Box, InputAdornment, TextField, createFilterOptions } from "@mui/material";
import { PublicRounded } from "@mui/icons-material";
import { t } from "../../../lib/i18n";
import { FLAG_SVG, PRIORITY_COUNTRIES } from "./flags";

/**
 * ISO 3166-1 alfa-2. Los nombres no se guardan aquí: los da `Intl.DisplayNames` en español, así que
 * esta lista solo decide qué códigos se ofrecen. El valor que se guarda sigue siendo el código.
 */
const ISO_CODES = (
  "AD AE AF AG AI AL AM AO AR AS AT AU AW AX AZ BA BB BD BE BF BG BH BI BJ BL BM BN BO BQ BR BS BT BW BY BZ " +
  "CA CC CD CF CG CH CI CK CL CM CN CO CR CU CV CW CX CY CZ DE DJ DK DM DO DZ EC EE EG EH ER ES ET FI FJ FK " +
  "FM FO FR GA GB GD GE GF GG GH GI GL GM GN GP GQ GR GT GU GW GY HK HN HR HT HU ID IE IL IM IN IO IQ IR IS " +
  "IT JE JM JO JP KE KG KH KI KM KN KP KR KW KY KZ LA LB LC LI LK LR LS LT LU LV LY MA MC MD ME MF MG MH MK " +
  "ML MM MN MO MP MQ MR MS MT MU MV MW MX MY MZ NA NC NE NF NG NI NL NO NP NR NU NZ OM PA PE PF PG PH PK PL " +
  "PM PN PR PS PT PW PY QA RE RO RS RU RW SA SB SC SD SE SG SH SI SK SL SM SN SO SR SS ST SV SX SY SZ TC TD " +
  "TG TH TJ TK TL TM TN TO TR TT TV TW TZ UA UG UM US UY UZ VA VC VE VG VI VN VU WF WS YE YT ZA ZM ZW"
).split(" ");

const COLLATOR = new Intl.Collator("es", { sensitivity: "base" });

let displayNames: Intl.DisplayNames | null = null;
function countryName(code: string): string {
  try {
    displayNames ??= new Intl.DisplayNames(["es"], { type: "region" });
    return displayNames.of(code) ?? code;
  } catch {
    return code;
  }
}

/** Prioritarios primero (en su orden), luego el resto alfabético por nombre en español. */
function buildOptions(): string[] {
  const priority = PRIORITY_COUNTRIES.filter((code) => ISO_CODES.includes(code));
  const rest = ISO_CODES.filter((code) => !priority.includes(code))
    .sort((a, b) => COLLATOR.compare(countryName(a), countryName(b)));
  return [...priority, ...rest];
}

const filter = createFilterOptions<string>({ stringify: (code) => `${countryName(code)} ${code}` });

/** Bandera como imagen (no `innerHTML`): el SVG viene del paquete, pero así ni siquiera hace falta confiar. */
export function CountryFlag({ code, size = 20 }: { code: string; size?: number }) {
  const svg = FLAG_SVG[code];
  if (!svg) {
    return <PublicRounded aria-hidden sx={{ fontSize: size, color: "text.secondary" }} />;
  }
  return (
    <Box
      component="img"
      alt=""
      aria-hidden
      data-testid={`flag-${code}`}
      src={`data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`}
      sx={{ width: size, height: Math.round((size * 2) / 3), borderRadius: "3px", boxShadow: "0 0 0 1px rgba(0,0,0,.12)", flex: "none", objectFit: "cover" }}
    />
  );
}

export interface CountrySelectProps {
  /** Código ISO alfa-2 en mayúsculas, o "" sin elegir. */
  value: string;
  onChange: (code: string) => void;
  onBlur?: () => void;
  label: string;
  required?: boolean;
  disabled?: boolean;
  error?: boolean;
  helperText?: string;
  placeholder?: string;
  fullWidth?: boolean;
}

/** Selector de país con bandera y nombre en español; guarda el código ISO de dos letras. */
export function CountrySelect(props: CountrySelectProps) {
  const options = useMemo(buildOptions, []);
  const value = props.value ? props.value.toUpperCase() : null;
  return (
    <Autocomplete
      size="small"
      fullWidth={props.fullWidth ?? true}
      disabled={props.disabled}
      options={options}
      value={value}
      onChange={(_event, next) => props.onChange(next ?? "")}
      onBlur={props.onBlur}
      filterOptions={filter}
      getOptionLabel={(code) => countryName(code)}
      isOptionEqualToValue={(option, selected) => option === selected}
      noOptionsText={t("Ningún país coincide")}
      autoHighlight
      renderOption={({ key, ...optionProps }, code) => (
        <Box component="li" key={key} {...optionProps} sx={{ display: "flex", alignItems: "center", gap: 1.25 }}>
          <CountryFlag code={code} />
          <Box component="span" sx={{ flex: 1, minWidth: 0 }}>{countryName(code)}</Box>
          <Box component="span" sx={{ color: "text.secondary", fontSize: 12, fontVariantNumeric: "tabular-nums" }}>{code}</Box>
        </Box>
      )}
      renderInput={(params) => (
        <TextField
          {...params}
          label={props.label}
          required={props.required}
          error={props.error}
          helperText={props.helperText}
          placeholder={props.placeholder}
          slotProps={{
            ...params.slotProps,
            input: {
              ...params.slotProps.input,
              startAdornment: value ? (
                <InputAdornment position="start" sx={{ ml: 0.5 }}><CountryFlag code={value} /></InputAdornment>
              ) : params.slotProps.input.startAdornment,
            },
          }}
        />
      )}
    />
  );
}
