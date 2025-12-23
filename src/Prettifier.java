
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Prettifier {

    /**
     * Entry point of the program.
     * Handles arguments, error messages and orchestrates reading, processing and
     * writing files.
     */
    public static void main(String[] args) {
        // Handle help flag
        if (args.length == 1 && "-h".equals(args[0])) {
            printUsage();
            return;
        }

        // If not exactly 3 arguments (input, output, airportLookup), show usage
        if (args.length != 3) {
            printUsage();
            return;
        }

        String inputPath = args[0];
        String outputPath = args[1];
        String airportLookupPath = args[2];

        File inputFile = new File(inputPath);
        File airportFile = new File(airportLookupPath);

        // Check existence of input file
        if (!inputFile.exists()) {
            System.out.println("Input not found");
            return;
        }

        // Check existence of airport lookup file
        if (!airportFile.exists()) {
            System.out.println("Airport lookup not found");
            return;
        }

        Map<String, AirportInfo> codeToAirport;
        try {
            // Load airport data (also validates for malformed data)
            codeToAirport = loadAirportLookup(airportFile.toPath());
        } catch (MalformedAirportLookupException e) {
            // Airport lookup malformed -> print message and exit without creating output
            System.out.println("Airport lookup malformed");
            return;
        } catch (IOException e) {
            // Any IO problem when reading airport lookup -> treat as malformed for
            // simplicity
            System.out.println("Airport lookup malformed");
            return;
        }

        try {
            // Read the entire input file as one string
            String content = Files.readString(inputFile.toPath(), StandardCharsets.UTF_8);

            // Step 1: normalize vertical whitespace and line breaks
            String normalized = normalizeWhitespace(content);

            // Step 2: collapse multiple blank lines
            String collapsed = collapseBlankLines(normalized);

            // Step 3: replace airport codes with names or cities
            String withAirports = replaceAirportCodes(collapsed, codeToAirport);

            // Step 4: format dates and times
            String prettified = replaceDatesAndTimes(withAirports);

            // Only now we write the output file. If we had errors earlier, we exited before
            // this.
            writeStringToFile(prettified, Path.of(outputPath));

            // Optional: also print to stdout (allowed by the spec)
            // System.out.println(prettified);

        } catch (IOException e) {
            // Any IO problem reading input or writing output -> print a simple message.
            // Spec does not require a specific message for this, so we keep it minimal.
            System.out.println("An error occurred while processing files");
        }
    }

    /**
     * Prints the usage information required by the specification.
     */
    private static void printUsage() {
        System.out.println("itinerary usage:");
        System.out.println("$ java Prettifier.java ./input.txt ./output.txt ./airport-lookup.csv");
    }

    /**
     * Reads the airport lookup CSV with dynamic column order.
     * Validates that:
     * - All required columns exist in the header.
     * - No data cells are blank.
     *
     * On any malformed data, throws MalformedAirportLookupException.
     */
    private static Map<String, AirportInfo> loadAirportLookup(Path csvPath)
            throws IOException, MalformedAirportLookupException {

        Map<String, AirportInfo> codeToAirport = new HashMap<>();

        try (BufferedReader reader = Files.newBufferedReader(csvPath, StandardCharsets.UTF_8)) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                throw new MalformedAirportLookupException("Empty CSV");
            }

            // Split header and find column indices by name
            String[] headers = headerLine.split(",", -1); // -1 keeps trailing empty strings
            Map<String, Integer> columnIndex = new HashMap<>();
            for (int i = 0; i < headers.length; i++) {
                String header = headers[i].trim();
                if (!header.isEmpty()) {
                    columnIndex.put(header, i);
                }
            }

            // Required columns
            String[] requiredColumns = {
                    "name",
                    "iso_country",
                    "municipality",
                    "icao_code",
                    "iata_code",
                    "coordinates"
            };

            // Check that all required columns exist
            for (String col : requiredColumns) {
                if (!columnIndex.containsKey(col)) {
                    throw new MalformedAirportLookupException("Missing column: " + col);
                }
            }

            String line;
            while ((line = reader.readLine()) != null) {
                // Split row with keep-empty behavior
                String[] cells = line.split(",", -1);

                // Check that row has at least as many cells as headers
                if (cells.length < headers.length) {
                    throw new MalformedAirportLookupException("Row has fewer cells than header");
                }

                // Extract each required cell by dynamic index
                String name = cells[columnIndex.get("name")].trim();
                String country = cells[columnIndex.get("iso_country")].trim();
                String municipality = cells[columnIndex.get("municipality")].trim();
                String icao = cells[columnIndex.get("icao_code")].trim();
                String iata = cells[columnIndex.get("iata_code")].trim();
                String coordinates = cells[columnIndex.get("coordinates")].trim();

                // If any field is blank, the whole lookup is considered malformed
                if (name.isEmpty() || country.isEmpty() || municipality.isEmpty()
                        || icao.isEmpty() || iata.isEmpty() || coordinates.isEmpty()) {
                    throw new MalformedAirportLookupException("Blank cell in airport lookup");
                }

                // Create a AirportInfo object
                AirportInfo airport = new AirportInfo(name, country, municipality, icao, iata, coordinates);

                // Map both IATA and ICAO codes to this AirportInfo
                // IATA: 3-letter code
                codeToAirport.put(iata.toUpperCase(Locale.ROOT), airport);
                // ICAO: 4-letter code
                codeToAirport.put(icao.toUpperCase(Locale.ROOT), airport);
            }
        }

        return codeToAirport;
    }

    /**
     * Normalizes vertical whitespace:
     * - Converts \r, \f and vertical tab (\u000B) to \n.
     * This ensures we only work with '\n' for line breaks.
     */
    private static String normalizeWhitespace(String input) {
        // Replace carriage return (\r) with newline
        String s = input.replace('\r', '\n');
        // Replace form feed (\f) with newline
        s = s.replace('\f', '\n');
        // Replace vertical tab (\u000B) with newline
        s = s.replace('\u000B', '\n');
        return s;
    }

    /**
     * Collapses multiple blank lines so that there is at most
     * one consecutive blank line (i.e., at most two consecutive '\n' characters).
     */
    private static String collapseBlankLines(String input) {
        StringBuilder result = new StringBuilder();
        int consecutiveNewlines = 0;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);

            if (c == '\n') {
                consecutiveNewlines++;
                // Append newline only if we didn't already append two in a row
                if (consecutiveNewlines <= 2) {
                    result.append(c);
                }
            } else {
                // Reset count when encountering a non-newline character
                consecutiveNewlines = 0;
                result.append(c);
            }
        }
        return result.toString();
    }

    /**
     * Replaces encoded airport codes with airport or city names.
     *
     * - *#LHR -> city name ("London")
     * - #LHR -> airport name
     * - ##EGLL -> airport name
     *
     * If the code is not found in the lookup, the text is left unchanged.
     */
    private static String replaceAirportCodes(String input, Map<String, AirportInfo> codeToAirport) {
        // Regex:
        // optional '*' indicating we want the city
        // then either '##' (ICAO) or '#' (IATA)
        // followed by 3 or 4 uppercase letters
        Pattern pattern = Pattern.compile("(\\*)?(##|#)([A-Z]{3,4})");
        Matcher matcher = pattern.matcher(input);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String star = matcher.group(1); // "*" or null
            String hashPart = matcher.group(2); // "#" or "##"
            String code = matcher.group(3); // 3-4 letters

            AirportInfo airport = codeToAirport.get(code.toUpperCase(Locale.ROOT));

            if (airport == null) {
                // No known airport -> keep original text unchanged
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
                continue;
            }

            boolean wantsCity = (star != null);

            String replacement;
            if (wantsCity) {
                // Replace with city (municipality)
                replacement = airport.city;
            } else {
                // Replace with airport name
                replacement = airport.name;
            }

            // Perform replacement with quoting to avoid special regex chars issues
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }

        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Replaces date and time tokens:
     *
     * D(ISO_DATETIME_WITH_OFFSET) -> "dd MMM uuuu"
     * T12(ISO_DATETIME_WITH_OFFSET) -> "hh:mma (±HH:MM)"
     * T24(ISO_DATETIME_WITH_OFFSET) -> "HH:mm (±HH:MM)"
     *
     * If the token is malformed or the date parsing fails, it is left unchanged.
     */
    private static String replaceDatesAndTimes(String input) {
        String result = input;

        // Replace D(...)
        result = replaceDatePattern(result, "D", DatePatternType.DATE);

        // Replace T12(...)
        result = replaceDatePattern(result, "T12", DatePatternType.TIME_12H);

        // Replace T24(...)
        result = replaceDatePattern(result, "T24", DatePatternType.TIME_24H);

        return result;
    }

    /**
     * Helper method which replaces tokens like PREFIX(ISO_DATE).
     *
     * @param text   The input text.
     * @param prefix Token prefix, e.g. "D", "T12", "T24".
     * @param type   The type of formatting to apply.
     */
    private static String replaceDatePattern(String text, String prefix, DatePatternType type) {
        // Regex to find PREFIX(....anything except closing parenthesis....)
        String regex = Pattern.quote(prefix) + "\\(([^)]+)\\)";
        Pattern pattern = Pattern.compile(regex);
        Matcher matcher = pattern.matcher(text);
        StringBuffer sb = new StringBuffer();

        while (matcher.find()) {
            String fullToken = matcher.group(0); // e.g. D(2007-04-05T12:30-02:00)
            String isoString = matcher.group(1); // inside the parentheses

            String replacement;
            try {
                // Parse ISO date-time with offset
                OffsetDateTime odt = OffsetDateTime.parse(isoString);

                switch (type) {
                    case DATE:
                        // Format: 05 Apr 2007
                        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.ENGLISH);
                        replacement = odt.toLocalDate().format(dateFormatter);
                        break;

                    case TIME_12H:
                        // Format time as "hh:mma" (e.g. "12:30PM")
                        DateTimeFormatter time12 = DateTimeFormatter.ofPattern("hh:mma", Locale.ENGLISH);
                        String timePart12 = odt.toLocalTime().format(time12);
                        // Normalize offset to "(+HH:MM)", treating Z as "+00:00"
                        String offset12 = formatOffset(odt.getOffset());
                        replacement = timePart12 + " " + offset12;
                        break;

                    case TIME_24H:
                        // Format time as "HH:mm" (e.g. "12:30")
                        DateTimeFormatter time24 = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
                        String timePart24 = odt.toLocalTime().format(time24);
                        String offset24 = formatOffset(odt.getOffset());
                        replacement = timePart24 + " " + offset24;
                        break;

                    default:
                        // Just in case, fall back to leaving it unchanged
                        replacement = fullToken;
                }

            } catch (DateTimeParseException e) {
                // Malformed date or offset -> leave unchanged
                replacement = fullToken;
            }

            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }

        matcher.appendTail(sb);
        return sb.toString();
    }

    /**
     * Formats a ZoneOffset as "(+HH:MM)".
     * If the offset is "Z" (UTC), return "(+00:00)".
     */
    private static String formatOffset(ZoneOffset offset) {
        String id = offset.getId(); // e.g. "+02:00" or "Z"
        if ("Z".equals(id)) {
            id = "+00:00";
        }
        return "(" + id + ")";
    }

    /**
     * Writes the given string to a file at the given path.
     * Overwrites the file if it already exists.
     */
    private static void writeStringToFile(String content, Path outputPath) throws IOException {
        // Use BufferedWriter for efficiency
        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writer.write(content);
        }
    }

    /**
     * Represents information about an airport from the CSV.
     */
    private static class AirportInfo {
        final String name;
        final String country;
        final String city;
        final String icao;
        final String iata;
        final String coordinates;

        AirportInfo(String name, String country, String city,
                String icao, String iata, String coordinates) {
            this.name = name;
            this.country = country;
            this.city = city;
            this.icao = icao;
            this.iata = iata;
            this.coordinates = coordinates;
        }
    }

    /**
     * Enum to distinguish between date-only, 12-hour time, and 24-hour time tokens.
     */
    private enum DatePatternType {
        DATE,
        TIME_12H,
        TIME_24H
    }

    /**
     * Custom exception thrown when the airport lookup CSV
     * is malformed according to the problem specification.
     */
    private static class MalformedAirportLookupException extends Exception {
        MalformedAirportLookupException(String message) {
            super(message);
        }
    }
}
