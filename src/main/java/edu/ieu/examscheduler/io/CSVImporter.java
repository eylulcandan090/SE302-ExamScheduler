package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Student;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Imports classrooms, courses, students, and course attendance lists from CSV files
 * into {@link DataManager} and returns user-facing warning/error messages instead of
 * throwing exceptions on invalid input.
 */
public class CSVImporter {

    private final Charset fallbackCharset;
    private final Set<String> importedCourseCodes = new HashSet<>();
    private final Set<String> importedStudentIds = new HashSet<>();
    private boolean courseListImported;
    private boolean studentListImported;

    public CSVImporter() {
        this(defaultWindowsCharset());
    }

    public CSVImporter(Charset fallbackCharset) {
        this.fallbackCharset = fallbackCharset != null ? fallbackCharset : defaultWindowsCharset();
    }

    // --- Public import methods ---

    /**
     * Imports classrooms and their capacities from a CSV file, replacing any previously
     * imported classrooms without duplicates and marking the current schedule as outdated.
     *
     * @return list of warning/error messages to display to the user (empty if none)
     */
    public List<String> importClassrooms(String path, DataManager dm) {
        List<String> warnings = new ArrayList<>();
        if (dm == null) {
            warnings.add("DataManager must not be null.");
            return warnings;
        }

        FileData data = readRawLines(path, warnings);
        if (data == null) {
            return warnings;
        }

        char separator = detectSeparator(data.lines.get(0).text);
        List<Classroom> classrooms = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();

        for (RawLine line : data.lines) {
            List<String> fields = splitLine(line.text, separator);
            if (fields.size() < 2) {
                warnings.add(data.fileName + ", line " + line.number + ": The line has too few fields.");
                continue;
            }
            String name = fields.get(0);
            if (name.isEmpty()) {
                warnings.add(data.fileName + ", line " + line.number + ": The classroom name is empty.");
                continue;
            }
            String capText = fields.get(1);
            int capacity = parsePositiveInt(capText);
            if (capacity <= 0) {
                String found = capText.isEmpty() ? "no value" : capText;
                warnings.add(data.fileName + ", line " + line.number + ": The capacity of " + name
                        + " must be a positive whole number, but " + found + " was found.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(name, line.number);
            if (firstLine != null) {
                warnings.add(data.fileName + ", line " + line.number + ": The classroom " + name
                        + " appears more than once (already defined in line " + firstLine + ").");
                continue;
            }
            classrooms.add(new Classroom(name, capacity));
        }

        if (classrooms.isEmpty()) {
            warnings.add(data.fileName + ": No valid classrooms found; existing data was not changed.");
            return warnings;
        }

        dm.setClassrooms(classrooms);
        dm.markScheduleOutdated();
        return warnings;
    }

    /**
     * Imports courses from a CSV file, replacing any previously imported courses without
     * duplicates while keeping existing student registrations for surviving courses.
     *
     * @return list of warning/error messages to display to the user (empty if none)
     */
    public List<String> importCourses(String path, DataManager dm) {
        List<String> warnings = new ArrayList<>();
        if (dm == null) {
            warnings.add("DataManager must not be null.");
            return warnings;
        }

        FileData data = readRawLines(path, warnings);
        if (data == null) {
            return warnings;
        }

        char separator = detectSeparator(data.lines.get(0).text);
        List<String> codes = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();

        for (RawLine line : data.lines) {
            List<String> fields = splitLine(line.text, separator);
            String code = fields.isEmpty() ? "" : fields.get(0);
            if (code.isEmpty()) {
                warnings.add(data.fileName + ", line " + line.number + ": The course code is empty.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(code, line.number);
            if (firstLine != null) {
                warnings.add(data.fileName + ", line " + line.number + ": The course " + code
                        + " appears more than once (already defined in line " + firstLine + ").");
                continue;
            }
            codes.add(code);
        }

        if (codes.isEmpty()) {
            warnings.add(data.fileName + ": No valid courses found; existing data was not changed.");
            return warnings;
        }

        courseListImported = true;
        importedCourseCodes.clear();
        importedCourseCodes.addAll(codes);

        Map<String, Course> oldCourses = new HashMap<>();
        for (Course c : dm.getCourses()) {
            oldCourses.put(c.getCourseCode(), c);
        }
        Map<String, Student> students = copyStudentsWithoutCourses(dm.getStudents());
        List<Course> updated = new ArrayList<>();

        for (String code : codes) {
            Course fresh = new Course(code);
            Course old = oldCourses.get(code);
            if (old != null) {
                for (Student s : old.getRegisteredStudents()) {
                    Student kept = students.computeIfAbsent(s.getStudentId(), Student::new);
                    fresh.addStudent(kept);
                    kept.addCourse(fresh);
                }
            }
            updated.add(fresh);
        }

        dm.setCourses(updated);
        dm.setStudents(new ArrayList<>(students.values()));
        dm.markScheduleOutdated();
        return warnings;
    }

    /**
     * Imports students from a CSV file, replacing any previously imported students without
     * duplicates while keeping existing course registrations for surviving students.
     *
     * @return list of warning/error messages to display to the user (empty if none)
     */
    public List<String> importStudents(String path, DataManager dm) {
        List<String> warnings = new ArrayList<>();
        if (dm == null) {
            warnings.add("DataManager must not be null.");
            return warnings;
        }

        FileData data = readRawLines(path, warnings);
        if (data == null) {
            return warnings;
        }

        char separator = detectSeparator(data.lines.get(0).text);
        List<String> ids = new ArrayList<>();
        Map<String, Integer> seen = new HashMap<>();

        for (RawLine line : data.lines) {
            List<String> fields = splitLine(line.text, separator);
            String id = fields.isEmpty() ? "" : fields.get(0);
            if (id.isEmpty()) {
                warnings.add(data.fileName + ", line " + line.number + ": The student ID is empty.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(id, line.number);
            if (firstLine != null) {
                warnings.add(data.fileName + ", line " + line.number + ": The student " + id
                        + " appears more than once (already defined in line " + firstLine + ").");
                continue;
            }
            ids.add(id);
        }

        if (ids.isEmpty()) {
            warnings.add(data.fileName + ": No valid students found; existing data was not changed.");
            return warnings;
        }

        studentListImported = true;
        importedStudentIds.clear();
        Map<String, Student> students = new LinkedHashMap<>();
        for (String id : ids) {
            importedStudentIds.add(id);
            students.put(id, new Student(id));
        }

        List<Course> updatedCourses = new ArrayList<>();
        for (Course old : dm.getCourses()) {
            Course fresh = new Course(old.getCourseCode());
            for (Student s : old.getRegisteredStudents()) {
                Student kept = students.get(s.getStudentId());
                if (kept != null) {
                    fresh.addStudent(kept);
                    kept.addCourse(fresh);
                }
            }
            updatedCourses.add(fresh);
        }

        dm.setStudents(new ArrayList<>(students.values()));
        dm.setCourses(updatedCourses);
        dm.markScheduleOutdated();
        return warnings;
    }

    /**
     * Imports courses together with their registered students from an attendance list CSV file.
     * Supports both two-line blocks ({@code CourseCode} followed by {@code ['Std_ID_1', ...]})
     * and single-line rows ({@code CourseCode;Std_ID_1,Std_ID_2}).
     * Replaces previous registrations without creating duplicates and marks the schedule outdated.
     *
     * @return list of warning/error messages to display to the user (empty if none)
     */
    public List<String> importAttendanceLists(String path, DataManager dm) {
        List<String> warnings = new ArrayList<>();
        if (dm == null) {
            warnings.add("DataManager must not be null.");
            return warnings;
        }

        FileData data = readRawLines(path, warnings);
        if (data == null) {
            return warnings;
        }

        Map<String, Course> courses = new LinkedHashMap<>();
        Map<String, Student> students = new LinkedHashMap<>();
        if (studentListImported) {
            for (Student s : dm.getStudents()) {
                if (importedStudentIds.contains(s.getStudentId())) {
                    students.put(s.getStudentId(), new Student(s.getStudentId()));
                }
            }
        }

        Map<String, Integer> seenCourses = new HashMap<>();
        int validCourseEntries = 0;

        for (int i = 0; i < data.lines.size(); i++) {
            RawLine current = data.lines.get(i);
            String trimmed = current.text.strip();

            if (trimmed.startsWith("[")) {
                warnings.add(data.fileName + ", line " + current.number
                        + ": Student list found without a preceding course code.");
                continue;
            }

            String courseCode;
            List<String> studentTokens;
            int studentLineNumber;

            if (hasFieldSeparator(trimmed)) {
                char sep = detectSeparator(trimmed);
                List<String> fields = splitLine(trimmed, sep);
                courseCode = fields.get(0);
                studentTokens = new ArrayList<>();
                for (int f = 1; f < fields.size(); f++) {
                    studentTokens.addAll(parseStudentList(fields.get(f)));
                }
                studentLineNumber = current.number;
            } else {
                courseCode = clean(trimmed);
                if (i + 1 < data.lines.size() && data.lines.get(i + 1).text.strip().startsWith("[")) {
                    RawLine next = data.lines.get(++i);
                    studentTokens = parseStudentList(next.text);
                    studentLineNumber = next.number;
                } else {
                    studentTokens = List.of();
                    studentLineNumber = current.number;
                }
            }

            if (courseCode.isEmpty()) {
                warnings.add(data.fileName + ", line " + current.number + ": The course code is empty.");
                continue;
            }

            Integer firstLine = seenCourses.putIfAbsent(courseCode, current.number);
            if (firstLine != null) {
                warnings.add(data.fileName + ", line " + current.number + ": The course " + courseCode
                        + " appears more than once (already defined in line " + firstLine + ").");
                continue;
            }

            if (courseListImported && !importedCourseCodes.contains(courseCode)) {
                warnings.add(data.fileName + ", line " + current.number + ": Course " + courseCode
                        + " is not in the imported course list and was skipped.");
                continue;
            }

            Course course = new Course(courseCode);
            Set<String> seenInCourse = new HashSet<>();
            for (String studentId : studentTokens) {
                if (studentId.isEmpty()) {
                    continue;
                }
                if (!seenInCourse.add(studentId)) {
                    warnings.add(data.fileName + ", line " + studentLineNumber + ": Duplicate student "
                            + studentId + " in course " + courseCode + " was skipped.");
                    continue;
                }
                if (studentListImported && !importedStudentIds.contains(studentId)) {
                    warnings.add(data.fileName + ", line " + studentLineNumber + ": Student "
                            + studentId + " in course " + courseCode
                            + " is not in the imported student list and was skipped.");
                    continue;
                }
                Student student = students.computeIfAbsent(studentId, Student::new);
                course.addStudent(student);
                student.addCourse(course);
            }

            if (course.getStudentCount() == 0) {
                warnings.add("Warning: Course " + courseCode + " has no registered students.");
            }
            courses.put(courseCode, course);
            validCourseEntries++;
        }

        if (validCourseEntries == 0) {
            warnings.add(data.fileName + ": No valid course registrations found; existing data was not changed.");
            return warnings;
        }

        if (courseListImported) {
            for (Course existing : dm.getCourses()) {
                if (importedCourseCodes.contains(existing.getCourseCode())
                        && !courses.containsKey(existing.getCourseCode())) {
                    courses.put(existing.getCourseCode(), new Course(existing.getCourseCode()));
                    warnings.add("Warning: Course " + existing.getCourseCode() + " has no registered students.");
                }
            }
        }

        dm.setCourses(new ArrayList<>(courses.values()));
        dm.setStudents(new ArrayList<>(students.values()));
        dm.markScheduleOutdated();
        return warnings;
    }

    /**
     * Validates all imported data in {@link DataManager} before scheduling (FR12).
     *
     * @return list of error/warning messages (empty if data is ready for scheduling)
     */
    public List<String> validateImportData(DataManager dm) {
        List<String> warnings = new ArrayList<>();
        if (dm == null) {
            warnings.add("DataManager must not be null.");
            return warnings;
        }

        if (dm.getClassrooms().isEmpty()) {
            warnings.add("No classrooms have been imported.");
        }
        if (dm.getCourses().isEmpty()) {
            warnings.add("No courses have been imported.");
        }

        int totalCapacity = 0;
        for (Classroom c : dm.getClassrooms()) {
            totalCapacity += c.getCapacity();
        }

        for (Course c : dm.getCourses()) {
            if (c.getStudentCount() == 0) {
                warnings.add("Warning: Course " + c.getCourseCode() + " has no registered students.");
            } else if (totalCapacity > 0 && c.getStudentCount() > totalCapacity) {
                warnings.add("Warning: Course " + c.getCourseCode() + " has " + c.getStudentCount()
                        + " students, which exceeds total classroom capacity (" + totalCapacity + ").");
            }
        }
        return warnings;
    }

    // --- CSV reading helpers ---

    private record RawLine(int number, String text) {}

    private record FileData(String fileName, List<RawLine> lines) {}

    private FileData readRawLines(String path, List<String> warnings) {
        if (path == null || path.isBlank()) {
            warnings.add("The file path is empty.");
            return null;
        }
        Path file;
        try {
            file = Path.of(path.strip());
        } catch (InvalidPathException e) {
            warnings.add("Invalid file path: " + path);
            return null;
        }

        String fileName = file.getFileName() != null ? file.getFileName().toString() : path;
        byte[] bytes;
        try {
            bytes = Files.readAllBytes(file);
        } catch (IOException e) {
            warnings.add("Could not read file '" + fileName + "': " + e.getMessage());
            return null;
        }

        String text = decode(bytes);
        String[] rawLines = text.split("\\R", -1);
        List<RawLine> dataLines = new ArrayList<>();
        boolean first = true;

        for (int i = 0; i < rawLines.length; i++) {
            if (isBlank(rawLines[i])) {
                continue;
            }
            if (first) {
                first = false;
                if (rawLines[i].chars().noneMatch(Character::isDigit)) {
                    continue; // header line
                }
            }
            dataLines.add(new RawLine(i + 1, rawLines[i]));
        }

        if (dataLines.isEmpty()) {
            warnings.add(fileName + ": The file contains no data lines.");
            return null;
        }
        return new FileData(fileName, dataLines);
    }

    private String decode(byte[] bytes) {
        int offset = (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xEF
                && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF) ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset))
                    .toString();
        } catch (CharacterCodingException e) {
            return new String(bytes, fallbackCharset);
        }
    }

    private static boolean isBlank(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isWhitespace(c) && c != ';' && c != ',' && c != '"') {
                return false;
            }
        }
        return true;
    }

    private static boolean hasFieldSeparator(String line) {
        boolean inQuotes = false;
        int brackets = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '[') {
                brackets++;
            } else if (!inQuotes && c == ']' && brackets > 0) {
                brackets--;
            } else if (!inQuotes && brackets == 0 && (c == ';' || c == '\t' || c == ',')) {
                return true;
            }
        }
        return false;
    }

    private static char detectSeparator(String line) {
        int semi = 0, tab = 0, comma = 0;
        boolean inQuotes = false;
        int brackets = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '[') {
                brackets++;
            } else if (!inQuotes && c == ']' && brackets > 0) {
                brackets--;
            } else if (!inQuotes && brackets == 0) {
                if (c == ';') semi++;
                else if (c == '\t') tab++;
                else if (c == ',') comma++;
            }
        }
        if (tab > semi && tab >= comma) return '\t';
        if (comma > semi && comma > tab) return ',';
        return ';';
    }

    private static List<String> splitLine(String line, char separator) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        int brackets = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '[') {
                brackets++;
            } else if (!inQuotes && c == ']' && brackets > 0) {
                brackets--;
            } else if (!inQuotes && brackets == 0 && c == separator) {
                fields.add(clean(current.toString()));
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        fields.add(clean(current.toString()));
        return fields;
    }

    private static List<String> parseStudentList(String raw) {
        String s = raw.strip();
        while (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).strip();
        }
        if (s.length() >= 2 && s.startsWith("[") && s.endsWith("]")) {
            s = s.substring(1, s.length() - 1).strip();
        }
        List<String> ids = new ArrayList<>();
        if (s.isEmpty()) {
            return ids;
        }
        for (String part : s.split("[,;]")) {
            String cleaned = cleanToken(part);
            if (!cleaned.isEmpty()) {
                ids.add(cleaned);
            }
        }
        return ids;
    }

    private static String clean(String raw) {
        String s = raw.strip();
        if (s.length() >= 2 && s.startsWith("[") && s.endsWith("]")) {
            return s.substring(1, s.length() - 1).strip();
        }
        while (s.length() >= 2 && s.startsWith("\"") && s.endsWith("\"")) {
            s = s.substring(1, s.length() - 1).strip();
        }
        return s;
    }

    private static String cleanToken(String raw) {
        String s = raw.strip();
        while (s.length() >= 2
                && ((s.startsWith("\"") && s.endsWith("\""))
                || (s.startsWith("'") && s.endsWith("'")))) {
            s = s.substring(1, s.length() - 1).strip();
        }
        return s;
    }

    private static int parsePositiveInt(String text) {
        try {
            int n = Integer.parseInt(text);
            return n > 0 ? n : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static Map<String, Student> copyStudentsWithoutCourses(List<Student> students) {
        Map<String, Student> map = new LinkedHashMap<>();
        for (Student s : students) {
            map.put(s.getStudentId(), new Student(s.getStudentId()));
        }
        return map;
    }

    private static Charset defaultWindowsCharset() {
        try {
            Charset cs = Charset.forName(System.getProperty("native.encoding", "windows-1252"));
            return cs.equals(StandardCharsets.UTF_8) ? Charset.forName("windows-1252") : cs;
        } catch (IllegalArgumentException e) {
            return Charset.forName("windows-1252");
        }
    }
}
