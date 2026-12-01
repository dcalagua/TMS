// Banderas SVG (country-flag-icons, MIT) de los países que más usa la suite: América Latina primero.
// SVG y no emoji: Windows no dibuja banderas emoji. Solo estos ~33 (≈18 kB sin comprimir) viajan en
// el bundle; el resto de países se muestra con un globo neutro.
import {
  PE, EC, BO, CO, CL, MX, AR, BR, UY, PY, VE, PA, CR, GT, HN, SV, NI, DO, CU, PR, US, CA, ES, PT, FR, IT, DE, GB, NL, CN, JP, KR, IN,
} from "country-flag-icons/string/3x2";
export const FLAG_SVG: Readonly<Record<string, string>> = { PE, EC, BO, CO, CL, MX, AR, BR, UY, PY, VE, PA, CR, GT, HN, SV, NI, DO, CU, PR, US, CA, ES, PT, FR, IT, DE, GB, NL, CN, JP, KR, IN };

/** Países que aparecen primero en la lista, en este orden. */
export const PRIORITY_COUNTRIES: readonly string[] = ["PE", "EC", "BO", "CO", "CL", "MX", "AR", "BR", "UY", "PY", "VE", "PA", "CR", "GT", "HN", "SV", "NI", "DO", "CU", "PR"];
