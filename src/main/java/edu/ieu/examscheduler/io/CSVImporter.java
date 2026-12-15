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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
        this.fallbackCharset = fallbackCharset;
    }

    // --- File imports ---

    public ImportReport<Classroom> importClassrooms(String path) throws IOException {
        Path file = Path.of(path.strip());
        String fileName = file.getFileName().toString();
        ImportReport<Classroom> report = new ImportReport<>("Classrooms", fileName);
        Map<String, Integer> seen = new HashMap<>();

        for (Line line : readDataLines(file)) {
            if (line.fields.size() < 2) {
                report.reject(line.number, "The line has too few fields.");
                continue;
            }
            String name = line.fields.get(0);
            if (name.isEmpty()) {
                report.reject(line.number, "The classroom name is empty.");
                continue;
            }
            String capText = line.fields.get(1);
            int capacity = parsePositiveInt(capText);
            if (capacity <= 0) {
                String found = capText.isEmpty() ? "no value" : capText;
                report.reject(line.number, "The capacity of " + name
                        + " must be a positive whole number, but " + found + " was found.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(name, line.number);
            if (firstLine != null) {
                report.reject(line.number, "The classroom " + name
                        + " appears more than once in the file. It was already defined in line "
                        + firstLine + ", so line " + line.number + " is rejected.");
                continue;
            }
            report.accept(new Classroom(name, capacity));
        }
        return report;
    }

    public ImportReport<Course> importCourses(String path) throws IOException {
        Path file = Path.of(path.strip());
        ImportReport<Course> report = new ImportReport<>("Courses", file.getFileName().toString());
        Map<String, Integer> seen = new HashMap<>();

        for (Line line : readDataLines(file)) {
            String code = line.fields.get(0);
            if (code.isEmpty()) {
                report.reject(line.number, "The course code is empty.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(code, line.number);
            if (firstLine != null) {
                report.reject(line.number, "The course " + code
                        + " appears more than once in the file. It was already defined in line "
                        + firstLine + ", so line " + line.number + " is rejected.");
                continue;
            }
            report.accept(new Course(code));
        }
        return report;
    }

    public ImportReport<Student> importStudents(String path) throws IOException {
        Path file = Path.of(path.strip());
        ImportReport<Student> report = new ImportReport<>("Students", file.getFileName().toString());
        Map<String, Integer> seen = new HashMap<>();

        for (Line line : readDataLines(file)) {
            String id = line.fields.get(0);
            if (id.isEmpty()) {
                report.reject(line.number, "The student ID is empty.");
                continue;
            }
            Integer firstLine = seen.putIfAbsent(id, line.number);
            if (firstLine != null) {
                report.reject(line.number, "The student " + id
                        + " appears more than once in the file. It was already defined in line "
                        + firstLine + ", so line " + line.number + " is rejected.");
                continue;
            }
            report.accept(new Student(id));
        }
        return report;
    }

    // --- Re-import & mark schedule as outdated ---

    public ImportReport<Classroom> reimportClassrooms(String path, DataManager dm) throws IOException {
        ImportReport<Classroom> report = importClassrooms(path);
        dm.setClassrooms(report.getRecords());
        report.messages.addAll(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    public ImportReport<Course> reimportCourses(String path, DataManager dm) throws IOException {
        ImportReport<Course> report = importCourses(path);

        courseListImported = true;
        importedCourseCodes.clear();
        for (Course c : report.getRecords()) {
            importedCourseCodes.add(c.getCourseCode());
        }

        // Keep registrations of surviving courses; drop removed courses
        Map<String, Course> oldCourses = new HashMap<>();
        for (Course c : dm.getCourses()) {
            oldCourses.put(c.getCourseCode(), c);
        }
        Map<String, Student> students = copyStudentsWithoutCourses(dm.getStudents());
        List<Course> updated = new ArrayList<>();

        for (Course incoming : report.getRecords()) {
            Course fresh = new Course(incoming.getCourseCode());
            Course old = oldCourses.get(incoming.getCourseCode());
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
        report.messages.addAll(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    public ImportReport<Student> reimportStudents(String path, DataManager dm) throws IOException {
        ImportReport<Student> report = importStudents(path);

        studentListImported = true;
        importedStudentIds.clear();
        Map<String, Student> students = new LinkedHashMap<>();
        for (Student s : report.getRecords()) {
            importedStudentIds.add(s.getStudentId());
            students.put(s.getStudentId(), new Student(s.getStudentId()));
        }

        // Keep registrations of surviving students; drop removed students from all courses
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
        report.messages.addAll(validateImportData(dm));
        dm.markScheduleOutdated();
        return report;
    }

    // --- Consistency checks ---

    public List<String> validateImportData(DataManager dm) {
        List<String> messages = new ArrayList<>();
        boolean changed = false;

        Map<String, Student> students = new LinkedHashMap<>();
        for (Student s : dm.getStudents()) {
            if (studentListImported && !importedStudentIds.contains(s.getStudentId())) {
                changed = true;
            } else {
                students.put(s.getStudentId(), new Student(s.getStudentId()));
            }
        }

        List<Course> validCourses = new ArrayList<>();
        for (Course old : dm.getCourses()) {
            if (courseListImported && !importedCourseCodes.contains(old.getCourseCode())) {
                messages.add("Course " + old.getCourseCode()
                        + " in the registrations is not in the imported course list and was rejected.");
                changed = true;
                continue;
            }
            Course fresh = new Course(old.getCourseCode());
            for (Student s : old.getRegisteredStudents()) {
                if (studentListImported && !importedStudentIds.contains(s.getStudentId())) {
                    messages.add("Student " + s.getStudentId() + " in " + old.getCourseCode()
                            + " is not in the imported student list and was rejected.");
                    changed = true;
                    continue;
                }
                Student kept = students.computeIfAbsent(s.getStudentId(), Student::new);
                fresh.addStudent(kept);
                kept.addCourse(fresh);
            }
            validCourses.add(fresh);
        }

        if (changed) {
            dm.setCourses(validCourses);
            dm.setStudents(new ArrayList<>(students.values()));
            dm.markScheduleOutdated();
        }

        for (Course c : dm.getCourses()) {
            if (c.getStudentCount() == 0) {
                messages.add("Warning: Course " + c.getCourseCode() + " has no registered students.");
            }
        }
        return messages;
    }

    // --- CSV reading helpers ---

    private record Line(int number, List<String> fields) {}

    private List<Line> readDataLines(Path file) throws IOException {
        byte[] bytes = Files.readAllBytes(file);
        String text = decode(bytes);
        String[] rawLines = text.split("\\R", -1);

        List<Integer> dataIndexes = new ArrayList<>();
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
            dataIndexes.add(i);
        }
        if (dataIndexes.isEmpty()) {
            throw new IOException(file.getFileName() + ": The file contains no data line.");
        }

        char separator = detectSeparator(rawLines[dataIndexes.get(0)]);
        List<Line> result = new ArrayList<>();
        for (int idx : dataIndexes) {
            result.add(new Line(idx + 1, splitLine(rawLines[idx], separator)));
        }
        return result;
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

    // --- Import report ---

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

        public List<T> getRecords() { return Collections.unmodifiableList(records); }
        public List<String> getMessages() { return Collections.unmodifiableList(messages); }
        public int getAcceptedCount() { return records.size(); }
        public int getRejectedCount() { return rejectedCount; }
        public boolean hasProblems() { return !messages.isEmpty(); }
        public String getSummary() {
            return kind + ": " + records.size() + " accepted, " + rejectedCount + " rejected";
        }
    }
}
