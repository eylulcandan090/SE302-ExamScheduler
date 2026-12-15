package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Student;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;

/**
 * Reads CSV files (classroom, course, student), reports invalid and inconsistent
 * rows, and applies re-imports to {@link DataManager} while marking the schedule
 * as outdated (Sections 2.2.5 - 2.2.7).
 */
public class CSVImporter {

    private static final char[] SEPARATORS = {';', '\t', ','};
    private static final char DEFAULT_SEPARATOR = ';';

    private final Charset fallbackCharset;
    private final Set<String> importedCourseCodes = new HashSet<>();
    private final Set<String> importedStudentIds = new HashSet<>();
    private boolean courseListImported;
    private boolean studentListImported;

    public CSVImporter() {
        this(defaultFallbackCharset());
    }

    public CSVImporter(Charset fallbackCharset) {
        this.fallbackCharset = Objects.requireNonNull(fallbackCharset, "fallbackCharset");
    }

    // ================================================================ file imports

    public ImportReport<Classroom> importClassrooms(String path) throws IOException {
        Path file = toPath(path);
        List<Line> lines = read(file);
        ImportReport<Classroom> report = new ImportReport<>("Classrooms", fileNameOf(file));
        Map<String, Integer> lineOfName = new HashMap<>();

        for (Line line : lines) {
            int n = line.number();
            if (line.fields().size() < 2) {
                report.reject(n, "The line has too few fields. A classroom name and a seating capacity "
                        + "are expected, separated by a comma, a semicolon or a tab.");
                continue;
            }
            String name = line.field(0);
            if (name.isEmpty()) {
                report.reject(n, "The classroom name is empty.");
                continue;
            }
            String capacityText = line.field(1);
            Integer capacity = parsePositiveInt(capacityText);
            if (capacity == null) {
                String found = capacityText.isEmpty() ? "no value" : capacityText;
                report.reject(n, "The capacity of " + name + " must be a positive whole number, but "
                        + found + " was found.");
                continue;
            }
            if (isDuplicate(lineOfName, name, n, "The classroom", report)) {
                continue;
            }
            report.accept(new Classroom(name, capacity));
        }
        return report;
    }

    public ImportReport<Course> importCourses(String path) throws IOException {
        return importIdentifiers(path, "Courses", "course code", "The course", Course::new);
    }

    public ImportReport<Student> importStudents(String path) throws IOException {
        return importIdentifiers(path, "Students", "student ID", "The student", Student::new);
    }

    private <T> ImportReport<T> importIdentifiers(String path, String kind, String fieldName,
                                                  String itemName, Function<String, T> create)
            throws IOException {
        Path file = toPath(path);
        List<Line> lines = read(file);
        ImportReport<T> report = new ImportReport<>(kind, fileNameOf(file));
        Map<String, Integer> lineOfId = new HashMap<>();

        for (Line line : lines) {
            String id = line.field(0);
            if (id.isEmpty()) {
                report.reject(line.number(), "The " + fieldName + " is empty.");
                continue;
            }
            if (isDuplicate(lineOfId, id, line.number(), itemName, report)) {
                continue;
            }
            report.accept(create.apply(id));
        }
        return report;
    }

    // =========================================== re-import & schedule outdated

    /**
     * Imports a classroom CSV file, replaces the classrooms in {@code dm}, runs
     * consistency checks, and marks the schedule as outdated (or discards it if
     * a classroom used by an exam was removed). If the file cannot be read,
     * {@code dm} is left unchanged.
     */
    public ImportReport<Classroom> reimportClassrooms(String path, DataManager dm) throws IOException {
        ImportReport<Classroom> report = importClassrooms(path);
        dm.setClassrooms(report.getRecords());
        report.addConsistencyMessages(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    /**
     * Imports a course list CSV file and replaces the courses in {@code dm}
     * according to Table 4: surviving courses keep their registrations, new
     * courses start without students, and removed courses are removed together
     * with their registrations.
     */
    public ImportReport<Course> reimportCourses(String path, DataManager dm) throws IOException {
        ImportReport<Course> report = importCourses(path);

        courseListImported = true;
        importedCourseCodes.clear();
        for (Course c : report.getRecords()) {
            importedCourseCodes.add(c.getCourseCode());
        }

        Map<String, Course> existingCourses = new HashMap<>();
        for (Course c : dm.getCourses()) {
            existingCourses.put(c.getCourseCode(), c);
        }

        Map<String, Student> rebuiltStudents = new LinkedHashMap<>();
        for (Student s : dm.getStudents()) {
            rebuiltStudents.put(s.getStudentId(), new Student(s.getStudentId()));
        }

        List<Course> updatedCourses = new ArrayList<>();
        for (Course incoming : report.getRecords()) {
            Course fresh = new Course(incoming.getCourseCode());
            Course old = existingCourses.get(incoming.getCourseCode());
            if (old != null) {
                for (Student s : old.getRegisteredStudents()) {
                    Student target = rebuiltStudents.computeIfAbsent(s.getStudentId(), Student::new);
                    fresh.addStudent(target);
                    target.addCourse(fresh);
                }
            }
            updatedCourses.add(fresh);
        }

        dm.setCourses(updatedCourses);
        dm.setStudents(new ArrayList<>(rebuiltStudents.values()));
        report.addConsistencyMessages(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    /**
     * Imports a student list CSV file and replaces the students in {@code dm}
     * according to Table 4: surviving students keep their registrations, new
     * students start without courses, and removed students are removed from all
     * courses.
     */
    public ImportReport<Student> reimportStudents(String path, DataManager dm) throws IOException {
        ImportReport<Student> report = importStudents(path);

        studentListImported = true;
        importedStudentIds.clear();
        Map<String, Student> rebuiltStudents = new LinkedHashMap<>();
        for (Student incoming : report.getRecords()) {
            importedStudentIds.add(incoming.getStudentId());
            rebuiltStudents.put(incoming.getStudentId(), new Student(incoming.getStudentId()));
        }

        List<Course> rebuiltCourses = new ArrayList<>();
        for (Course oldCourse : dm.getCourses()) {
            Course freshCourse = new Course(oldCourse.getCourseCode());
            for (Student s : oldCourse.getRegisteredStudents()) {
                Student kept = rebuiltStudents.get(s.getStudentId());
                if (kept != null) {
                    freshCourse.addStudent(kept);
                    kept.addCourse(freshCourse);
                }
            }
            rebuiltCourses.add(freshCourse);
        }

        dm.setStudents(new ArrayList<>(rebuiltStudents.values()));
        dm.setCourses(rebuiltCourses);
        report.addConsistencyMessages(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    // ================================================ consistency validation

    /**
     * Checks consistency across all data currently in {@code dm} (Table 3):
     * <ul>
     *   <li>If a course list was imported, courses not in it are removed and reported.</li>
     *   <li>If a student list was imported, registrations for students not in it are
     *       removed and reported.</li>
     *   <li>Courses with no registered students are kept with a warning.</li>
     * </ul>
     */
    public List<String> validateImportData(DataManager dm) {
        List<String> messages = new ArrayList<>();
        boolean changed = false;

        Map<String, Student> rebuiltStudents = new LinkedHashMap<>();
        for (Student s : dm.getStudents()) {
            if (studentListImported && !importedStudentIds.contains(s.getStudentId())) {
                changed = true;
                continue;
            }
            rebuiltStudents.put(s.getStudentId(), new Student(s.getStudentId()));
        }

        List<Course> validCourses = new ArrayList<>();
        for (Course oldCourse : dm.getCourses()) {
            if (courseListImported && !importedCourseCodes.contains(oldCourse.getCourseCode())) {
                messages.add("Course " + oldCourse.getCourseCode()
                        + " in the registrations is not in the imported course list and was rejected.");
                changed = true;
                continue;
            }
            Course freshCourse = new Course(oldCourse.getCourseCode());
            for (Student s : oldCourse.getRegisteredStudents()) {
                if (studentListImported && !importedStudentIds.contains(s.getStudentId())) {
                    messages.add("Student " + s.getStudentId() + " in " + oldCourse.getCourseCode()
                            + " is not in the imported student list and was rejected.");
                    changed = true;
                    continue;
                }
                Student target = rebuiltStudents.computeIfAbsent(s.getStudentId(), Student::new);
                freshCourse.addStudent(target);
                target.addCourse(freshCourse);
            }
            validCourses.add(freshCourse);
        }

        if (changed) {
            dm.setCourses(validCourses);
            dm.setStudents(new ArrayList<>(rebuiltStudents.values()));
            dm.markScheduleOutdated();
        }

        for (Course c : dm.getCourses()) {
            if (c.getStudentCount() == 0) {
                messages.add("Warning: Course " + c.getCourseCode() + " has no registered students.");
            }
        }
        return messages;
    }

    // ======================================================== record helpers

    private static boolean isDuplicate(Map<String, Integer> firstLines, String id, int n,
                                       String itemName, ImportReport<?> report) {
        Integer firstLine = firstLines.putIfAbsent(id, n);
        if (firstLine == null) {
            return false;
        }
        report.reject(n, itemName + " " + id + " appears more than once in the file. It was already "
                + "defined in line " + firstLine + ", so line " + n + " is rejected.");
        return true;
    }

    private static Integer parsePositiveInt(String text) {
        if (text.isEmpty() || !text.chars().allMatch(c -> c >= '0' && c <= '9')) {
            return null;
        }
        try {
            int value = Integer.parseInt(text);
            return value > 0 ? value : null;
        } catch (NumberFormatException tooLarge) {
            return null;
        }
    }

    // ======================================================= tolerant reading

    private record Line(int number, List<String> fields) {
        String field(int index) {
            return index < fields.size() ? fields.get(index) : "";
        }
    }

    private static Charset defaultFallbackCharset() {
        String nativeName = System.getProperty("native.encoding");
        if (nativeName != null) {
            try {
                Charset charset = Charset.forName(nativeName);
                if (!charset.equals(StandardCharsets.UTF_8)) {
                    return charset;
                }
            } catch (IllegalArgumentException ignored) {
                // fall back to windows-1252
            }
        }
        return Charset.forName("windows-1252");
    }

    private static Path toPath(String path) throws IOException {
        if (path == null || path.isBlank()) {
            throw new IOException("No file was selected.");
        }
        try {
            return Path.of(path.strip());
        } catch (InvalidPathException e) {
            throw new IOException(path + ": The file cannot be opened because the path is not valid.", e);
        }
    }

    private static String fileNameOf(Path path) {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }

    private List<Line> read(Path path) throws IOException {
        String fileName = fileNameOf(path);
        String text = decode(readBytes(path, fileName));

        String[] rawLines = text.split("\\R", -1);
        List<Integer> dataLineIndexes = new ArrayList<>();
        boolean firstNonBlankLine = true;
        for (int i = 0; i < rawLines.length; i++) {
            if (isBlank(rawLines[i])) {
                continue;
            }
            if (firstNonBlankLine) {
                firstNonBlankLine = false;
                if (isHeader(rawLines[i])) {
                    continue;
                }
            }
            dataLineIndexes.add(i);
        }
        if (dataLineIndexes.isEmpty()) {
            throw new IOException(fileName + ": The file contains no data line.");
        }

        char separator = detectSeparator(rawLines, dataLineIndexes);
        List<Line> lines = new ArrayList<>();
        for (int index : dataLineIndexes) {
            lines.add(new Line(index + 1, splitLine(rawLines[index], separator)));
        }
        return lines;
    }

    private static byte[] readBytes(Path path, String fileName) throws IOException {
        try {
            return Files.readAllBytes(path);
        } catch (NoSuchFileException e) {
            throw new IOException(fileName + ": The file cannot be opened because it does not exist.", e);
        } catch (AccessDeniedException e) {
            throw new IOException(fileName + ": The file cannot be opened because access to it is denied.", e);
        } catch (IOException | SecurityException e) {
            throw new IOException(fileName + ": The file cannot be opened: " + e.getMessage(), e);
        }
    }

    private String decode(byte[] bytes) {
        boolean bom = bytes.length >= 3
                && (bytes[0] & 0xFF) == 0xEF && (bytes[1] & 0xFF) == 0xBB && (bytes[2] & 0xFF) == 0xBF;
        int offset = bom ? 3 : 0;
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            return decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.length - offset)).toString();
        } catch (CharacterCodingException notUtf8) {
            return new String(bytes, fallbackCharset);
        }
    }

    private static boolean isBlank(String line) {
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (!Character.isWhitespace(c) && c != ';' && c != ',' && c != '"' && c != '\u00A0') {
                return false;
            }
        }
        return true;
    }

    private static boolean isHeader(String line) {
        return line.chars().noneMatch(Character::isDigit);
    }

    private static char detectSeparator(String[] rawLines, List<Integer> dataLineIndexes) {
        for (int index : dataLineIndexes) {
            int[] counts = new int[SEPARATORS.length];
            String line = rawLines[index];
            boolean inQuotes = false;
            int bracketDepth = 0;
            for (int i = 0; i < line.length(); i++) {
                char c = line.charAt(i);
                if (c == '"') {
                    inQuotes = !inQuotes;
                } else if (!inQuotes && c == '[') {
                    bracketDepth++;
                } else if (!inQuotes && c == ']' && bracketDepth > 0) {
                    bracketDepth--;
                } else if (!inQuotes && bracketDepth == 0) {
                    for (int s = 0; s < SEPARATORS.length; s++) {
                        if (c == SEPARATORS[s]) {
                            counts[s]++;
                        }
                    }
                }
            }
            int best = -1;
            for (int s = 0; s < SEPARATORS.length; s++) {
                if (counts[s] > 0 && (best < 0 || counts[s] > counts[best])) {
                    best = s;
                }
            }
            if (best >= 0) {
                return SEPARATORS[best];
            }
        }
        return DEFAULT_SEPARATOR;
    }

    private static List<String> splitLine(String line, char separator) {
        List<String> fields = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        int bracketDepth = 0;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (!inQuotes && c == '[') {
                bracketDepth++;
            } else if (!inQuotes && c == ']' && bracketDepth > 0) {
                bracketDepth--;
            } else if (!inQuotes && bracketDepth == 0 && c == separator) {
                fields.add(cleanField(current.toString()));
                current.setLength(0);
                continue;
            }
            current.append(c);
        }
        fields.add(cleanField(current.toString()));
        return fields;
    }

    private static String cleanField(String raw) {
        String value = raw.strip();
        if (value.length() >= 2 && value.startsWith("[") && value.endsWith("]")) {
            return value.substring(1, value.length() - 1).strip();
        }
        while (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            value = value.substring(1, value.length() - 1).replace("\"\"", "\"").strip();
        }
        return value;
    }

    // ========================================================== import report

    public static class ImportReport<T> {

        private final String kind;
        private final String fileName;
        private final List<T> records = new ArrayList<>();
        private final List<String> messages = new ArrayList<>();
        private int rejectedCount;

        ImportReport(String kind, String fileName) {
            this.kind = kind;
            this.fileName = fileName;
        }

        void accept(T record) {
            records.add(record);
        }

        void reject(int lineNumber, String reason) {
            rejectedCount++;
            messages.add(fileName + ", line " + lineNumber + ": " + reason);
        }

        void addConsistencyMessages(List<String> consistencyMessages) {
            messages.addAll(consistencyMessages);
        }

        public String getKind() {
            return kind;
        }

        public String getFileName() {
            return fileName;
        }

        public List<T> getRecords() {
            return Collections.unmodifiableList(records);
        }

        public int getAcceptedCount() {
            return records.size();
        }

        public int getRejectedCount() {
            return rejectedCount;
        }

        public List<String> getMessages() {
            return Collections.unmodifiableList(messages);
        }

        public boolean hasProblems() {
            return !messages.isEmpty();
        }

        public String getSummary() {
            return kind + ": " + getAcceptedCount() + " accepted, " + rejectedCount + " rejected";
        }

        @Override
        public String toString() {
            return getSummary();
        }
    }
}
