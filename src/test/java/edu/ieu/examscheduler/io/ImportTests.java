package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for CSVImporter covering FR1, FR12, FR13, FR21, and NFR7.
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

    // --------------------------------------------------------- FR1: classroom file

    @Test
    void importSampleClassroomsFile() throws Exception {
        List<String> warnings = importer.importClassrooms(
                sampleResource("sampleData_AllClassroomsAndTheirCapacities.csv"), dm);

        assertTrue(warnings.isEmpty());
        assertEquals(10, dm.getClassrooms().size());
        assertEquals("Classroom_01", dm.getClassrooms().get(0).getName());
        assertEquals("Classroom_10", dm.getClassrooms().get(9).getName());
        assertEquals(40, dm.getClassrooms().get(1).getCapacity());
    }

    @Test
    void importClassroomsSupportsCommaTabQuotesBomAndWindowsCodePage() throws Exception {
        List<String> w1 = importer.importClassrooms(
                writeFile("comma.csv", "Name,Capacity\n\"Room, A1\",\" 45 \"\nB_2,30\n"), dm);
        assertTrue(w1.isEmpty());
        assertEquals(2, dm.getClassrooms().size());
        assertEquals("Room, A1", dm.getClassrooms().get(0).getName());
        assertEquals(45, dm.getClassrooms().get(0).getCapacity());

        List<String> w2 = importer.importClassrooms(
                writeFile("tab.csv", "A_1\t20\nB_2\t35\n"), dm);
        assertTrue(w2.isEmpty());
        assertEquals(35, dm.getClassrooms().get(1).getCapacity());

        byte[] bom = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};
        byte[] utf8 = "Derslik_Ç1;40\n".getBytes(StandardCharsets.UTF_8);
        byte[] withBom = new byte[bom.length + utf8.length];
        System.arraycopy(bom, 0, withBom, 0, bom.length);
        System.arraycopy(utf8, 0, withBom, bom.length, utf8.length);
        Path bomFile = tempDir.resolve("bom.csv");
        Files.write(bomFile, withBom);
        assertTrue(importer.importClassrooms(bomFile.toString(), dm).isEmpty());
        assertEquals("Derslik_Ç1", dm.getClassrooms().get(0).getName());

        Path ansiFile = tempDir.resolve("ansi.csv");
        Files.write(ansiFile, "Sınıf_Ç1;40\n".getBytes(WINDOWS_1254));
        assertTrue(importer.importClassrooms(ansiFile.toString(), dm).isEmpty());
        assertEquals("Sınıf_Ç1", dm.getClassrooms().get(0).getName());
    }

    // ----------------------------------------- FR1: courses, students & attendance

    @Test
    void importSampleCoursesStudentsAndAttendanceLists() throws Exception {
        assertTrue(importer.importCourses(sampleResource("sampleData_AllCourses.csv"), dm).isEmpty());
        assertEquals(20, dm.getCourses().size());
        assertEquals("CourseCode_01", dm.getCourses().get(0).getCourseCode());

        assertTrue(importer.importStudents(sampleResource("sampleData_AllStudents.csv"), dm).isEmpty());
        assertEquals(250, dm.getStudents().size());
        assertEquals("Std_ID_001", dm.getStudents().get(0).getStudentId());

        List<String> warnings = importer.importAttendanceLists(
                sampleResource("sampleData_AllAttendanceLists.csv"), dm);
        assertTrue(warnings.isEmpty());
        assertEquals(20, dm.getCourses().size());
        assertEquals(250, dm.getStudents().size());
        assertEquals(40, dm.getCourses().get(0).getStudentCount());
        assertTrue(dm.getCourses().get(0).getRegisteredStudents().contains(new Student("Std_ID_170")));
    }

    @Test
    void importAttendanceListsStandaloneAndSingleLineFormat() throws Exception {
        // Standalone without importing separate courses/students files first
        List<String> warnings = importer.importAttendanceLists(
                sampleResource("sampleData_AllAttendanceLists.csv"), dm);
        assertTrue(warnings.isEmpty());
        assertEquals(20, dm.getCourses().size());
        assertEquals(40, dm.getCourses().get(0).getStudentCount());
        assertFalse(dm.getStudents().isEmpty());

        // Single-line format: CourseCode;Std_1,Std_2
        String singleLine = "CourseCode_01;Std_ID_001,Std_ID_002\nCourseCode_02;['Std_ID_002', 'Std_ID_003']\n";
        List<String> w2 = importer.importAttendanceLists(writeFile("single.csv", singleLine), dm);
        assertTrue(w2.isEmpty());
        assertEquals(2, dm.getCourses().size());
        assertEquals(3, dm.getStudents().size());
        assertEquals(2, dm.getCourses().get(0).getStudentCount());
        assertEquals(2, dm.getCourses().get(1).getStudentCount());
    }

    // ----------------------------------------- FR12 & NFR7: validation & no crashes

    @Test
    void importClassroomsRejectsInvalidRowsAndReportsLineNumbers() throws Exception {
        String content = String.join("\n",
                "Classroom_01;40",    // line 1
                "Classroom_02",       // line 2: too few fields
                " ;30",               // line 3: empty name
                "Classroom_04;abc",   // line 4: invalid capacity
                "Classroom_05;0",     // line 5: zero capacity
                "Classroom_06;-10",   // line 6: negative capacity
                "Classroom_07;",      // line 7: missing capacity
                "Classroom_01;50");   // line 8: duplicate

        List<String> warnings = importer.importClassrooms(writeFile("bad_rooms.csv", content), dm);

        assertEquals(1, dm.getClassrooms().size());
        assertEquals(40, dm.getClassrooms().get(0).getCapacity());
        assertEquals(7, warnings.size());
        assertTrue(warnings.get(0).contains("line 2"));
        assertTrue(warnings.get(1).contains("line 3"));
        assertTrue(warnings.get(2).contains("line 4"));
        assertTrue(warnings.get(3).contains("line 5"));
        assertTrue(warnings.get(4).contains("line 6"));
        assertTrue(warnings.get(5).contains("line 7"));
        assertTrue(warnings.get(6).contains("line 8"));
    }

    @Test
    void invalidOrMissingFilesReturnWarningsWithoutCrashingAndKeepExistingData() throws Exception {
        importer.importClassrooms(writeFile("rooms.csv", "Classroom_01;40\n"), dm);

        assertFalse(importer.importClassrooms(null, dm).isEmpty());
        assertFalse(importer.importClassrooms("   ", dm).isEmpty());
        assertFalse(importer.importClassrooms(tempDir.resolve("missing.csv").toString(), dm).isEmpty());
        assertFalse(importer.importClassrooms(writeFile("empty.csv", ""), dm).isEmpty());
        assertFalse(importer.importClassrooms(writeFile("header.csv", "Name;Capacity\n\n"), dm).isEmpty());
        assertFalse(importer.importClassrooms(writeFile("all_bad.csv", "RoomA;-5\nRoomB;abc\n"), dm).isEmpty());

        // Existing valid data must remain intact
        assertEquals(1, dm.getClassrooms().size());
        assertEquals("Classroom_01", dm.getClassrooms().get(0).getName());
    }

    @Test
    void importAttendanceListsWarnsOnDuplicatesUnknownItemsAndEmptyCourses() throws Exception {
        importer.importCourses(writeFile("courses.csv", "CourseCode_01\nCourseCode_02\n"), dm);
        importer.importStudents(writeFile("students.csv", "Std_ID_001\n"), dm);

        String attendance = String.join("\n",
                "CourseCode_01",
                "['Std_ID_001', 'Std_ID_001', 'Std_ID_999']",
                "CourseCode_99",
                "['Std_ID_001']");

        List<String> warnings = importer.importAttendanceLists(writeFile("att.csv", attendance), dm);

        assertEquals(2, dm.getCourses().size());
        assertEquals(1, dm.getCourses().get(0).getStudentCount());
        assertEquals(0, dm.getCourses().get(1).getStudentCount());
        assertTrue(warnings.stream().anyMatch(m -> m.contains("Duplicate student") && m.contains("Std_ID_001")));
        assertTrue(warnings.stream().anyMatch(m -> m.contains("Std_ID_999")));
        assertTrue(warnings.stream().anyMatch(m -> m.contains("CourseCode_99")));
        assertTrue(warnings.stream().anyMatch(m -> m.contains("CourseCode_02") && m.contains("no registered students")));
    }

    @Test
    void validateImportDataChecksMissingDataEmptyCoursesAndCapacity() throws Exception {
        List<String> emptyWarnings = importer.validateImportData(dm);
        assertEquals(2, emptyWarnings.size());

        importer.importClassrooms(writeFile("small_room.csv", "Room_1;2\n"), dm);
        importer.importAttendanceLists(
                writeFile("att.csv", "Course_1\n['S1', 'S2', 'S3']\nCourse_2\n[]\n"), dm);

        List<String> warnings = importer.validateImportData(dm);
        assertTrue(warnings.stream().anyMatch(m -> m.contains("Course_1") && m.contains("exceeds total classroom capacity")));
        assertTrue(warnings.stream().anyMatch(m -> m.contains("Course_2") && m.contains("no registered students")));
    }

    // ----------------------------- FR13 & FR21: re-import & schedule outdated

    @Test
    void reimportingClassroomsReplacesDataWithoutDuplicatesAndMarksScheduleOutdated() throws Exception {
        importer.importClassrooms(writeFile("rooms_v1.csv", "Classroom_01;40\n"), dm);
        importer.importAttendanceLists(writeFile("att.csv", "CourseCode_01\n['Std_ID_001']\n"), dm);

        ExamPeriod period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        dm.setExamPeriod(period);
        Schedule schedule = new Schedule(period);
        schedule.addExam(new Exam(dm.getCourses().get(0),
                new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(dm.getClassrooms().get(0))));
        dm.setCurrentSchedule(schedule);
        assertFalse(dm.getCurrentSchedule().isOutdated());

        List<String> warnings = importer.importClassrooms(
                writeFile("rooms_v2.csv", "Classroom_01;30\nClassroom_02;50\n"), dm);

        assertTrue(warnings.isEmpty());
        assertEquals(2, dm.getClassrooms().size());
        assertEquals(30, dm.getClassrooms().get(0).getCapacity());
        assertNotNull(dm.getCurrentSchedule());
        assertTrue(dm.getCurrentSchedule().isOutdated());
    }

    @Test
    void reimportingWithoutUsedClassroomDiscardsSchedule() throws Exception {
        importer.importClassrooms(writeFile("rooms_v1.csv", "Classroom_01;40\nClassroom_02;40\n"), dm);
        importer.importAttendanceLists(writeFile("att.csv", "CourseCode_01\n['Std_ID_001']\n"), dm);

        ExamPeriod period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        dm.setExamPeriod(period);
        Schedule schedule = new Schedule(period);
        schedule.addExam(new Exam(dm.getCourses().get(0),
                new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(dm.getClassrooms().get(0))));
        dm.setCurrentSchedule(schedule);

        importer.importClassrooms(writeFile("rooms_v2.csv", "Classroom_02;40\n"), dm);
        assertNull(dm.getCurrentSchedule());
    }

    @Test
    void reimportingCoursesAndStudentsReplacesDataAndPreservesSurvivingRegistrations() throws Exception {
        importer.importAttendanceLists(writeFile("att.csv",
                "CourseCode_01\n['Std_ID_001', 'Std_ID_002']\nCourseCode_02\n['Std_ID_001']\n"), dm);

        importer.importCourses(writeFile("courses_v2.csv", "CourseCode_01\nCourseCode_03\n"), dm);
        assertEquals(2, dm.getCourses().size());
        assertEquals(2, dm.getCourses().get(0).getStudentCount());
        assertFalse(dm.getStudents().get(0).getCourses().contains(new Course("CourseCode_02")));

        importer.importStudents(writeFile("students_v2.csv", "Std_ID_001\nStd_ID_003\n"), dm);
        assertEquals(2, dm.getStudents().size());
        assertEquals(List.of(new Student("Std_ID_001")), dm.getCourses().get(0).getRegisteredStudents());
    }
}
