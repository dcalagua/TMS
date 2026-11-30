package com.ebim.tms.shared.imports;

import com.ebim.tms.shared.api.InvalidRequestException;
import com.ebim.tms.shared.io.DelimitedTextReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * Reads an uploaded XLSX or CSV file into a raw grid of strings - the one place besides the order
 * import that touches Apache POI (see {@code ModuleBoundaryTest.spreadsheet_library_stays_inside_the_import}).
 *
 * <p>Every entity import in the codebase (Locations, Carriers, Vehicle Types, Vehicles) reads its
 * upload through this class rather than each carrying its own copy of workbook-reading code, the
 * way {@code com.ebim.tms.orders.application.imports.OrderImportParser} originally did before this
 * package existed. What downstream code sees is always {@code List<List<String>>} of trimmed-free
 * text; column mapping is {@link ImportGridMapper}'s job, not this class's.
 */
public final class ImportGrid {

    private static final DateTimeFormatter ISO_TIME = DateTimeFormatter.ofPattern("HH:mm");

    /**
     * The largest uncompressed part of a workbook POI will inflate (security review 2026-11-30, NS-05). An
     * upload is at most 2 MB, but POI's defaults admit a 100:1 inflation and 4 GB entries, and the whole
     * sheet becomes an in-memory DOM: a crafted 2 MB file could take the heap every tenant shares. A real
     * 5 000-row order sheet is a few MB of XML. JVM-wide by POI's design; these two packages are POI's only
     * readers.
     */
    public static final long MAX_PART_BYTES = 24L * 1024 * 1024;
    /** Rows read from a sheet, blanks included; a row with content past it refuses the file (NS-05). */
    public static final int MAX_GRID_ROWS = 20_000;
    /** Columns read from a row; anything past it is ignored - no template is a tenth as wide (NS-05). */
    public static final int MAX_COLUMNS = 200;

    static {
        ZipSecureFile.setMaxEntrySize(MAX_PART_BYTES);
    }

    private ImportGrid() {}

    /** An .xlsx opened under {@link #MAX_PART_BYTES}: the one way this codebase opens an uploaded workbook. */
    public static XSSFWorkbook openWorkbook(byte[] content) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(content));
    }

    /**
     * The last row index worth reading: the sheet's own, capped at {@link #MAX_GRID_ROWS} past the first.
     * Spreadsheets often carry formatted but empty rows down to the bottom of the sheet; those are ignored.
     * A row with content past the cap refuses the file.
     */
    public static int lastRowToRead(Sheet sheet) {
        int first = Math.max(0, sheet.getFirstRowNum());
        int last = sheet.getLastRowNum();
        int cap = first + MAX_GRID_ROWS - 1;
        if (last <= cap) {
            return last;
        }
        for (Row row : sheet) {
            if (row.getRowNum() > cap && hasContent(row)) {
                throw new InvalidRequestException("The file has more than " + MAX_GRID_ROWS
                        + " rows. Split it into smaller files.");
            }
        }
        return cap;
    }

    /** The number of cells worth reading in a row, at most {@link #MAX_COLUMNS}. */
    public static int lastCellToRead(Row row) {
        return Math.min(row.getLastCellNum(), MAX_COLUMNS);
    }

    private static boolean hasContent(Row row) {
        for (Cell cell : row) {
            CellType type = cell.getCellType();
            if (type != CellType.BLANK && !(type == CellType.STRING && cell.getStringCellValue().isBlank())) {
                return true;
            }
        }
        return false;
    }

    public static List<List<String>> read(byte[] content, ImportFormat format) {
        return switch (format) {
            case XLSX -> readWorkbook(content);
            case CSV -> DelimitedTextReader.read(content);
        };
    }

    /**
     * Reads the first sheet, not a sheet found by name: the template names it, but an operator who
     * rebuilt the file in their own workbook did not, and refusing that file would be a rule about
     * naming rather than about data.
     */
    private static List<List<String>> readWorkbook(byte[] content) {
        try (var workbook = openWorkbook(content)) {
            if (workbook.getNumberOfSheets() == 0) {
                throw new InvalidRequestException("The workbook has no sheets.");
            }
            Sheet sheet = workbook.getSheetAt(0);
            List<List<String>> grid = new ArrayList<>();
            int lastRow = lastRowToRead(sheet);
            for (int rowIndex = sheet.getFirstRowNum(); rowIndex <= lastRow; rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                grid.add(row == null ? List.of() : readRow(row));
            }
            return grid;
        } catch (IOException | RuntimeException failed) {
            if (failed instanceof InvalidRequestException invalid) {
                throw invalid;
            }
            // POI throws a variety of unchecked types for a corrupt or non-OOXML archive. The
            // caller gets one message; the cause stays in the server log, where it belongs.
            throw new InvalidRequestException(
                    "The file could not be read as an .xlsx workbook. Re-save it from the template and try again.");
        }
    }

    private static List<String> readRow(Row row) {
        List<String> cells = new ArrayList<>();
        int lastCell = lastCellToRead(row);
        for (int cellIndex = 0; cellIndex < lastCell; cellIndex++) {
            cells.add(readCell(row.getCell(cellIndex)));
        }
        return cells;
    }

    /**
     * Reads one cell as the text an operator sees, which for two cell types is not what a naive
     * {@code toString} produces - see {@code OrderImportParser}'s original javadoc for the
     * date-serial-number and whole-number-as-double pitfalls this avoids.
     */
    private static String readCell(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue();
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            case NUMERIC -> readNumeric(cell);
            default -> "";
        };
    }

    private static String readNumeric(Cell cell) {
        if (DateUtil.isCellDateFormatted(cell)) {
            var dateTime = cell.getLocalDateTimeCellValue();
            if (dateTime == null) {
                return "";
            }
            LocalDate date = dateTime.toLocalDate();
            LocalTime time = dateTime.toLocalTime();
            if (date.getYear() <= 1900) {
                return time.format(ISO_TIME);
            }
            return date.toString();
        }
        return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
    }
}
