package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.io.CSVImporter.ImportReport;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for CSVImporter (classroom, course and student files),
 * reporting of invalid and inconsistent rows, and re-import / schedule outdated handling.
 */
class ImportTests {

    private static final Charset WINDOWS_1254 = Charset.forName("windows-1254");

    @TempDir
    Path tempDir;

    private CSVImporter importer;
    private DataManager dm;

    @BeforeEach
    void setUp() {
        importer = new CSVImporter(WINDOWS_1254);
        dm = DataManager.getInstance();
        dm.setClassrooms(List.of());
        dm.setCourses(List.of());
        dm.setStudents(List.of());
        dm.setExamPeriod(null);
        dm.setCurrentSchedule(null);
    }

    private String writeFile(String name, String content) throws IOException {
        Path file = tempDir.resolve(name);
        Files.writeString(file, content, StandardCharsets.UTF_8);
        return file.toString();
    }

    private static String sampleResource(String name) throws Exception {
        URL url = ImportTests.class.getResource("/csv/" + name);
        assertNotNull(url, "Missing test resource: " + name);
        return Path.of(url.toURI()).toString();
    }

    // --------------------------------------------------------- classroom file

    @Test
    void importSampleClassroomsFile() throws Exception {
        ImportReport<Classroom> report = importer.importClassrooms(
                sampleResource("sampleData_AllClassroomsAndTheirCapacities.csv"));

        assertEquals(10, report.getRecords().size());
        assertEquals("Classroom_01", report.getRecords().get(0).getName());
        assertEquals("Classroom_10", report.getRecords().get(9).getName());
        assertEquals(40, report.getRecords().get(1).getCapacity());
        assertEquals("Classrooms: 10 accepted, 0 rejected", report.getSummary());
        assertFalse(report.hasProblems());
    }

    @Test
    void importClassroomsSupportsCommaTabQuotesBomAndWindowsCodePage() throws Exception {
        ImportReport<Classroom> comma = importer.importClassrooms(
                writeFile("comma.csv", "Name,Capacity\n\"Room, A1\",\" 45 \"\nB_2,30\n"));
        assertEquals(2, comma.getAcceptedCount());
        assertEquals("Room, A1", comma.getRecords().get(0).getName());
        assertEquals(45, comma.getRecords().get(0).getCapacity());

        ImportReport<Classroom> tab = importer.importClassrooms(
                writeFile("tab.csv", "A_1\t20\nB_2\t35\n"));
        assertEquals(2, tab.getAcceptedCount());
        assertEquals(35, tab.getRecords().get(1).getCapacity());

        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] utf8 = "Derslik_Ç1;40\n".getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[bom.length + utf8.length];
        System.arraycopy(bom, 0, withBom, 0, bom.length);
        System.arraycopy(utf8, 0, withBom, bom.length, utf8.length);
        Path bomFile = tempDir.resolve("bom.csv");
        Files.write(bomFile, withBom);
        assertEquals("Derslik_Ç1", importer.importClassrooms(bomFile.toString()).getRecords().get(0).getName());

        Path ansiFile = tempDir.resolve("ansi.csv");
        Files.write(ansiFile, "Sınıf_Ç1;40\n".getBytes(WINDOWS_1254));
        assertEquals("Sınıf_Ç1", importer.importClassrooms(ansiFile.toString()).getRecords().get(0).getName());
    }

    @Test
    void importClassroomsRejectsInvalidRowsAndReportsLineNumbers() throws Exception {
        String content = String.join("\n",
                "Classroom_01;40",    // line 1
                "Classroom_02;40",    // line 2
                "Classroom_03;40",    // line 3
                "Classroom_04;abc",   // line 4: invalid capacity
                "Classroom_05;40",    // line 5
                "",                   // line 6: blank
                "Classroom_06;40",    // line 7
                "",                   // line 8: blank
                "Classroom_07;40",    // line 9
                "Classroom_08;40",    // line 10
                "Classroom_09;40",    // line 11
                "Classroom_07;50");   // line 12: duplicate

        ImportReport<Classroom> report = importer.importClassrooms(writeFile("classrooms.csv", content));

        assertEquals(8, report.getAcceptedCount());
        assertEquals(2, report.getRejectedCount());
        assertEquals("Classrooms: 8 accepted, 2 rejected", report.getSummary());
        assertEquals(List.of(
                "classrooms.csv, line 4: The capacity of Classroom_04 must be a positive whole number, but abc was found.",
                "classrooms.csv, line 12: The classroom Classroom_07 appears more than once in the file. "
                        + "It was already defined in line 9, so line 12 is rejected."),
                report.getMessages());

        Classroom room7 = report.getRecords().stream()
                .filter(c -> c.getName().equals("Classroom_07")).findFirst().orElseThrow();
        assertEquals(40, room7.getCapacity());
    }

    @Test
    void importClassroomsRejectsTooFewFieldsEmptyNameAndNonPositiveCapacity() throws Exception {
        String content = String.join("\n",
                "Classroom_01;40",
                "Classroom_02",       // too few fields
                " ;30",               // empty name
                "Classroom_04;0",     // zero capacity
                "Classroom_05;-10",   // negative capacity
                "Classroom_06;");     // missing capacity

        ImportReport<Classroom> report = importer.importClassrooms(writeFile("bad.csv", content));

        assertEquals(1, report.getAcceptedCount());
        assertEquals(5, report.getRejectedCount());
        assertTrue(report.getMessages().get(0).contains("line 2"));
        assertTrue(report.getMessages().get(1).contains("line 3"));
        assertTrue(report.getMessages().get(2).contains("line 4"));
        assertTrue(report.getMessages().get(3).contains("line 5"));
        assertTrue(report.getMessages().get(4).contains("line 6"));
    }

    @Test
    void unreadableOrEmptyFileThrowsIOException() throws Exception {
        assertThrows(IOException.class, () -> importer.importClassrooms(tempDir.resolve("missing.csv").toString()));
        assertThrows(IOException.class, () -> importer.importClassrooms(writeFile("empty.csv", "")));
        assertThrows(IOException.class, () -> importer.importClassrooms(writeFile("header.csv", "Name;Capacity\n\n")));
    }

    // -------------------------------------------------- course & student files

    @Test
    void importSampleCoursesAndStudentsFiles() throws Exception {
        ImportReport<Course> courses = importer.importCourses(sampleResource("sampleData_AllCourses.csv"));
        ImportReport<Student> students = importer.importStudents(sampleResource("sampleData_AllStudents.csv"));

        assertEquals(20, courses.getAcceptedCount());
        assertEquals(0, courses.getRejectedCount());
        assertEquals("CourseCode_01", courses.getRecords().get(0).getCourseCode());
        assertEquals("CourseCode_20", courses.getRecords().get(19).getCourseCode());

        assertEquals(250, students.getAcceptedCount());
        assertEquals(0, students.getRejectedCount());
        assertEquals("Std_ID_001", students.getRecords().get(0).getStudentId());
        assertEquals("Std_ID_250", students.getRecords().get(249).getStudentId());
    }

    @Test
    void importCoursesAndStudentsRejectDuplicates() throws Exception {
        ImportReport<Course> courses = importer.importCourses(
                writeFile("courses.csv", "Course\nCourseCode_01\nCourseCode_02\nCourseCode_01\n"));
        assertEquals(2, courses.getAcceptedCount());
        assertEquals(1, courses.getRejectedCount());
        assertEquals("Courses: 2 accepted, 1 rejected", courses.getSummary());
        assertTrue(courses.getMessages().get(0).contains("line 2"));
        assertTrue(courses.getMessages().get(0).contains("line 4"));

        ImportReport<Student> students = importer.importStudents(
                writeFile("students.csv", "Std_ID_001\nStd_ID_002\nStd_ID_001\n"));
        assertEquals(2, students.getAcceptedCount());
        assertEquals(1, students.getRejectedCount());
        assertEquals("Students: 2 accepted, 1 rejected", students.getSummary());
        assertTrue(students.getMessages().get(0).contains("line 1"));
        assertTrue(students.getMessages().get(0).contains("line 3"));
    }

    // -------------------------------------- consistency checks (validateImportData)

    @Test
    void validateImportDataRejectsUnknownCourseAndUnknownStudentAndWarnsEmptyCourse() throws Exception {
        importer.reimportCourses(writeFile("courses.csv", "CourseCode_01\nCourseCode_02\n"), dm);
        importer.reimportStudents(writeFile("students.csv", "Std_ID_001\n"), dm);

        Course c1 = dm.getCourses().get(0);
        Student s1 = dm.getStudents().get(0);
        Student unknownStudent = new Student("Std_ID_999");
        c1.addStudent(s1);
        s1.addCourse(c1);
        c1.addStudent(unknownStudent);
        unknownStudent.addCourse(c1);

        Course unknownCourse = new Course("CourseCode_99");
        unknownCourse.addStudent(s1);
        s1.addCourse(unknownCourse);
        dm.setCourses(List.of(c1, dm.getCourses().get(1), unknownCourse));

        List<String> messages = importer.validateImportData(dm);

        assertEquals(2, dm.getCourses().size());
        assertFalse(dm.getCourses().contains(unknownCourse));
        assertEquals(List.of(s1), dm.getCourses().get(0).getRegisteredStudents());
        assertEquals(3, messages.size());
        assertTrue(messages.stream().anyMatch(m -> m.contains("CourseCode_99")));
        assertTrue(messages.stream().anyMatch(m -> m.contains("Std_ID_999")));
        assertTrue(messages.stream().anyMatch(m -> m.contains("Warning") && m.contains("CourseCode_02")));
    }

    @Test
    void validateImportDataSkipsOptionalChecksWhenOptionalFilesNotImported() {
        Course c1 = new Course("CourseCode_01");
        Student s1 = new Student("Std_ID_001");
        c1.addStudent(s1);
        s1.addCourse(c1);
        dm.setCourses(List.of(c1));
        dm.setStudents(List.of(s1));

        List<String> messages = importer.validateImportData(dm);

        assertTrue(messages.isEmpty());
        assertEquals(1, dm.getCourses().size());
        assertEquals(1, dm.getCourses().get(0).getStudentCount());
    }

    // ----------------------------- re-import and marking schedule as outdated

    @Test
    void reimportingClassroomsUpdatesCapacityAndMarksScheduleOutdated() throws Exception {
        Classroom room1 = new Classroom("Classroom_01", 40);
        Course c1 = new Course("CourseCode_01");
        Student s1 = new Student("Std_ID_001");
        c1.addStudent(s1);
        s1.addCourse(c1);

        ExamPeriod period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        dm.setExamPeriod(period);
        dm.setClassrooms(List.of(room1));
        dm.setCourses(List.of(c1));
        dm.setStudents(List.of(s1));

        Schedule schedule = new Schedule(period);
        schedule.addExam(new Exam(c1, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(room1)));
        dm.setCurrentSchedule(schedule);
        assertFalse(dm.getCurrentSchedule().isOutdated());

        importer.reimportClassrooms(writeFile("rooms_v2.csv", "Classroom_01;30\nClassroom_02;50\n"), dm);

        assertEquals(2, dm.getClassrooms().size());
        assertEquals(30, dm.getClassrooms().get(0).getCapacity());
        assertNotNull(dm.getCurrentSchedule());
        assertTrue(dm.getCurrentSchedule().isOutdated());
    }

    @Test
    void reimportingWithoutUsedClassroomDiscardsSchedule() throws Exception {
        Classroom room1 = new Classroom("Classroom_01", 40);
        Classroom room2 = new Classroom("Classroom_02", 40);
        Course c1 = new Course("CourseCode_01");
        ExamPeriod period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        dm.setExamPeriod(period);
        dm.setClassrooms(List.of(room1, room2));
        dm.setCourses(List.of(c1));

        Schedule schedule = new Schedule(period);
        schedule.addExam(new Exam(c1, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(room1)));
        dm.setCurrentSchedule(schedule);

        importer.reimportClassrooms(writeFile("rooms_v2.csv", "Classroom_02;40\n"), dm);

        assertNull(dm.getCurrentSchedule());
    }

    @Test
    void reimportingCoursesAndStudentsPreservesRegistrationsAndRemovesDeletedItems() throws Exception {
        Course c1 = new Course("CourseCode_01");
        Course c2 = new Course("CourseCode_02");
        Student s1 = new Student("Std_ID_001");
        Student s2 = new Student("Std_ID_002");
        c1.addStudent(s1);
        c1.addStudent(s2);
        s1.addCourse(c1);
        s2.addCourse(c1);
        c2.addStudent(s1);
        s1.addCourse(c2);

        dm.setCourses(List.of(c1, c2));
        dm.setStudents(List.of(s1, s2));

        importer.reimportCourses(writeFile("courses_v2.csv", "CourseCode_01\nCourseCode_03\n"), dm);
        assertEquals(2, dm.getCourses().size());
        assertEquals(2, dm.getCourses().get(0).getStudentCount());
        assertFalse(dm.getStudents().get(0).getCourses().contains(c2));

        importer.reimportStudents(writeFile("students_v2.csv", "Std_ID_001\nStd_ID_003\n"), dm);
        assertEquals(2, dm.getStudents().size());
        assertEquals(List.of(s1), dm.getCourses().get(0).getRegisteredStudents());
    }

    @Test
    void failedReimportLeavesExistingDataUnchanged() throws Exception {
        importer.reimportClassrooms(writeFile("rooms.csv", "Classroom_01;40\n"), dm);

        assertThrows(IOException.class,
                () -> importer.reimportClassrooms(tempDir.resolve("missing.csv").toString(), dm));

        assertEquals(1, dm.getClassrooms().size());
        assertEquals("Classroom_01", dm.getClassrooms().get(0).getName());
    }
}
