package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for CSV export in {@link ScheduleExporter} covering FR4–FR7, FR10, and NFR7.
 */
class ScheduleExporterCsvTest {

    @TempDir
    Path tempDir;

    private ScheduleExporter exporter;
    private DataManager dm;

    private ExamPeriod period;
    private Classroom roomA;
    private Classroom roomB;
    private Classroom roomC;
    private Student s1;
    private Student s2;
    private Student s3;
    private Student s4;
    private Course course101;
    private Course course202;
    private Course course303;
    private Schedule schedule;

    @BeforeEach
    void setUp() {
        exporter = new ScheduleExporter();
        dm = DataManager.getInstance();
        clearDataManager();

        period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 30)));
        roomA = new Classroom("Room_A", 2);
        roomB = new Classroom("Room_B", 2);
        roomC = new Classroom("Room_C", 5);

        s1 = new Student("S001");
        s2 = new Student("S002");
        s3 = new Student("S003");
        s4 = new Student("S004");

        // Crowded course split across 2 classrooms (Room_A: 2 students, Room_B: 1 student)
        course202 = new Course("SE202");
        register(course202, s1, s2, s3);

        // Single-classroom course WITH seating assigned
        course101 = new Course("CS101");
        register(course101, s1, s4);

        // Single-classroom course WITHOUT seating map (tests fallback to registeredStudents.size())
        course303 = new Course("SE303");
        register(course303, s2, s4);

        TimeSlot day1Slot1 = new TimeSlot(1, 1, LocalTime.of(9, 0));
        TimeSlot day2Slot1 = new TimeSlot(2, 1, LocalTime.of(9, 0));
        TimeSlot day2Slot2 = new TimeSlot(2, 2, LocalTime.of(13, 30));

        Exam exam202 = new Exam(course202, day1Slot1, List.of(roomA, roomB));
        exam202.assignSeat(s1, roomA);
        exam202.assignSeat(s2, roomA);
        exam202.assignSeat(s3, roomB);

        Exam exam101 = new Exam(course101, day2Slot1, List.of(roomA));
        exam101.assignSeat(s1, roomA);
        exam101.assignSeat(s4, roomA);

        Exam exam303 = new Exam(course303, day2Slot2, List.of(roomB));
        // Deliberately leave seating empty for exam303

        schedule = new Schedule(period);
        // Add out of alphabetical order to verify sorting
        schedule.addExam(exam303);
        schedule.addExam(exam202);
        schedule.addExam(exam101);
    }

    @AfterEach
    void tearDown() {
        clearDataManager();
    }

    private void clearDataManager() {
        dm.setClassrooms(List.of());
        dm.setCourses(List.of());
        dm.setStudents(List.of());
        dm.setExamPeriod(null);
        dm.setCurrentSchedule(null);
    }

    private static void register(Course course, Student... students) {
        for (Student student : students) {
            course.addStudent(student);
            student.addCourse(course);
        }
    }

    @Test
    void exportCourseViewMatchesExpectedColumnsSortingAndCounts() throws Exception {
        Path out = tempDir.resolve("course.csv");
        exporter.exportToCSV(schedule, "course", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(List.of(
                "Course,Day,Time Slot,Start Time,Classroom,Students",
                "CS101,2,1,09:00,Room_A,2",
                "SE202,1,1,09:00,Room_A,2",
                "SE202,1,1,09:00,Room_B,1",
                "SE303,2,2,13:30,Room_B,2"
        ), lines);
    }

    @Test
    void exportClassroomViewWithDataManagerIncludesUnusedRoomsAndFreeSlots() throws Exception {
        dm.setClassrooms(List.of(roomC, roomB, roomA)); // unsorted to verify sorting

        Path out = tempDir.resolve("classroom.csv");
        exporter.exportToCSV(schedule, "classroom", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(List.of(
                "Classroom,Day,Time Slot,Start Time,Course,Students",
                "Room_A,1,1,09:00,SE202,2",
                "Room_A,1,2,13:30,Free,",
                "Room_A,2,1,09:00,CS101,2",
                "Room_A,2,2,13:30,Free,",
                "Room_B,1,1,09:00,SE202,1",
                "Room_B,1,2,13:30,Free,",
                "Room_B,2,1,09:00,Free,",
                "Room_B,2,2,13:30,SE303,2",
                "Room_C,1,1,09:00,Free,",
                "Room_C,1,2,13:30,Free,",
                "Room_C,2,1,09:00,Free,",
                "Room_C,2,2,13:30,Free,"
        ), lines);
    }

    @Test
    void exportClassroomViewFallsBackToScheduleClassroomsWhenDataManagerEmpty() throws Exception {
        Path out = tempDir.resolve("classroom_derived.csv");
        exporter.exportToCSV(schedule, "classroom", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        // Only Room_A and Room_B appear in schedule (4 slots each + 1 header = 9 lines)
        assertEquals(9, lines.size());
        assertEquals("Classroom,Day,Time Slot,Start Time,Course,Students", lines.get(0));
        assertTrue(lines.stream().noneMatch(l -> l.startsWith("Room_C,")));
        assertEquals("Room_A,1,1,09:00,SE202,2", lines.get(1));
        assertEquals("Room_B,1,1,09:00,SE202,1", lines.get(5));
    }

    @Test
    void exportStudentViewShowsExactAssignedRoomAndDashWhenUnseated() throws Exception {
        Path out = tempDir.resolve("student.csv");
        exporter.exportToCSV(schedule, "student", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(List.of(
                "Student,Course,Day,Time Slot,Start Time,Classroom",
                "S001,SE202,1,1,09:00,Room_A",
                "S001,CS101,2,1,09:00,Room_A",
                "S002,SE202,1,1,09:00,Room_A",
                "S002,SE303,2,2,13:30,-",
                "S003,SE202,1,1,09:00,Room_B",
                "S004,CS101,2,1,09:00,Room_A",
                "S004,SE303,2,2,13:30,-"
        ), lines);
    }

    @Test
    void exportDayViewListsAllDaysSlotsSplitRoomsAndEmptySlots() throws Exception {
        // Add a second exam in Day 1 Slot 1 to also verify course sorting within the same slot
        Course course050 = new Course("AA050");
        register(course050, s4);
        Exam exam050 = new Exam(course050, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(roomC));
        exam050.assignSeat(s4, roomC);
        schedule.addExam(exam050);

        Path out = tempDir.resolve("day.csv");
        exporter.exportToCSV(schedule, "day", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(List.of(
                "Day,Time Slot,Start Time,Course,Classroom,Students",
                "1,1,09:00,AA050,Room_C,1",
                "1,1,09:00,SE202,Room_A,2",
                "1,1,09:00,SE202,Room_B,1",
                "1,2,13:30,(empty),,",
                "2,1,09:00,CS101,Room_A,2",
                "2,2,13:30,SE303,Room_B,2"
        ), lines);
    }

    @Test
    void exportSupportsCaseInsensitiveAndTrimmedViewNamesAndCreatesParentDirs() throws Exception {
        Path courseFile = tempDir.resolve("nested/course_upper.csv");
        Path dayFile = tempDir.resolve("nested/day_upper.csv");
        Path classroomFile = tempDir.resolve("nested/classroom_mixed.csv");
        Path studentFile = tempDir.resolve("nested/student_padded.csv");

        exporter.exportToCSV(schedule, "Course", courseFile.toString());
        exporter.exportToCSV(schedule, "DAY", dayFile.toString());
        exporter.exportToCSV(schedule, "cLaSsRoOm", classroomFile.toString());
        exporter.exportToCSV(schedule, "  Student  ", studentFile.toString());

        assertEquals("Course,Day,Time Slot,Start Time,Classroom,Students",
                Files.readAllLines(courseFile, StandardCharsets.UTF_8).get(0));
        assertEquals("Day,Time Slot,Start Time,Course,Classroom,Students",
                Files.readAllLines(dayFile, StandardCharsets.UTF_8).get(0));
        assertEquals("Classroom,Day,Time Slot,Start Time,Course,Students",
                Files.readAllLines(classroomFile, StandardCharsets.UTF_8).get(0));
        assertEquals("Student,Course,Day,Time Slot,Start Time,Classroom",
                Files.readAllLines(studentFile, StandardCharsets.UTF_8).get(0));
    }

    @Test
    void exportEscapesSpecialCsvCharactersAndPreservesUtf8() throws Exception {
        Classroom specialRoom = new Classroom("Derslik, \"Ç1\"", 30);
        Course specialCourse = new Course("SE, \"302\"");
        Student specialStudent = new Student("Öğrenci, 1");
        register(specialCourse, specialStudent);

        ExamPeriod singleDay = new ExamPeriod(1, 1, List.of(LocalTime.of(10, 0)));
        Schedule specialSchedule = new Schedule(singleDay);
        Exam exam = new Exam(specialCourse, new TimeSlot(1, 1, LocalTime.of(10, 0)), List.of(specialRoom));
        exam.assignSeat(specialStudent, specialRoom);
        specialSchedule.addExam(exam);

        Path out = tempDir.resolve("escaped.csv");
        exporter.exportToCSV(specialSchedule, "student", out.toString());

        List<String> lines = Files.readAllLines(out, StandardCharsets.UTF_8);
        assertEquals(List.of(
                "Student,Course,Day,Time Slot,Start Time,Classroom",
                "\"Öğrenci, 1\",\"SE, \"\"302\"\"\",1,1,10:00,\"Derslik, \"\"Ç1\"\"\""
        ), lines);
    }

    @Test
    void exportRejectsInvalidInputsWithIllegalArgumentException() {
        Path out = tempDir.resolve("should_not_exist.csv");

        IllegalArgumentException nullSchedule = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(null, "course", out.toString()));
        assertEquals("Schedule cannot be null.", nullSchedule.getMessage());

        IllegalArgumentException nullView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(schedule, null, out.toString()));
        assertEquals("View cannot be null or blank.", nullView.getMessage());

        IllegalArgumentException blankView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(schedule, "   ", out.toString()));
        assertEquals("View cannot be null or blank.", blankView.getMessage());

        IllegalArgumentException unsupportedView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(schedule, "weekly", out.toString()));
        assertEquals("Unsupported view: weekly", unsupportedView.getMessage());

        IllegalArgumentException nullPath = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(schedule, "course", null));
        assertEquals("Output path cannot be null or blank.", nullPath.getMessage());

        IllegalArgumentException blankPath = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToCSV(schedule, "course", "   "));
        assertEquals("Output path cannot be null or blank.", blankPath.getMessage());

        assertFalse(Files.exists(out), "No file should be created when validation fails.");
    }
}
