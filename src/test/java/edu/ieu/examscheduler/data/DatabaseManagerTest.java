package edu.ieu.examscheduler.data;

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

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatabaseManagerTest {

    @TempDir
    Path tempDir;

    private DataManager dm;
    private DatabaseManager db;
    private Path dbFile;

    @BeforeEach
    void setUp() {
        dm = DataManager.getInstance();
        resetDataManager();
        dbFile = tempDir.resolve("test.db");
        db = new DatabaseManager(dbFile.toString());
        db.initializeDatabase();
    }

    private void resetDataManager() {
        dm.setCurrentSchedule(null);
        dm.setExamPeriod(null);
        dm.setStudents(List.of());
        dm.setCourses(List.of());
        dm.setClassrooms(List.of());
    }

    private ExamPeriod period(int days) {
        return new ExamPeriod(days, 3, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0), LocalTime.of(16, 0)));
    }

    /** 3 students, 2 courses, 2 classrooms, a 2-day period. */
    private void fillData() {
        Student s1 = new Student("Std_ID_001");
        Student s2 = new Student("Std_ID_002");
        Student s3 = new Student("Std_ID_003");
        Course c1 = new Course("CourseCode_01");
        Course c2 = new Course("CourseCode_02");
        for (Student s : List.of(s1, s2, s3)) {
            c1.addStudent(s);
            s.addCourse(c1);
        }
        c2.addStudent(s1);
        s1.addCourse(c2);
        dm.setStudents(List.of(s1, s2, s3));
        dm.setCourses(List.of(c1, c2));
        dm.setClassrooms(List.of(new Classroom("Classroom_01", 2), new Classroom("Classroom_02", 2)));
        dm.setExamPeriod(period(2));
    }

    private Schedule buildSchedule() {
        Course c1 = dm.getCourses().get(0);
        Course c2 = dm.getCourses().get(1);
        Classroom r1 = dm.getClassrooms().get(0);
        Classroom r2 = dm.getClassrooms().get(1);
        Schedule schedule = new Schedule(dm.getExamPeriod());
        Exam e1 = new Exam(c1, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(r1, r2));
        List<Student> students = c1.getRegisteredStudents();
        e1.assignSeat(students.get(0), r1);
        e1.assignSeat(students.get(1), r1);
        e1.assignSeat(students.get(2), r2);
        Exam e2 = new Exam(c2, new TimeSlot(2, 3, LocalTime.of(16, 0)), List.of(r2));
        e2.assignSeat(c2.getRegisteredStudents().get(0), r2);
        schedule.addExam(e1);
        schedule.addExam(e2);
        return schedule;
    }

    private int count(String table) throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table)) {
            rs.next();
            return rs.getInt(1);
        }
    }

    @Test
    void initializeCreatesTenTables() throws Exception {
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'")) {
            rs.next();
            assertEquals(10, rs.getInt(1));
        }
        assertTrue(db.isAvailable());
    }

    @Test
    void initializeTwiceKeepsExistingData() throws Exception {
        fillData();
        db.saveAllData(dm);
        db.initializeDatabase();
        assertEquals(2, count("classrooms"));
    }

    @Test
    void dataRoundTrip() {
        fillData();
        db.saveAllData(dm);
        resetDataManager();

        db.loadAllData(dm);

        assertEquals(2, dm.getClassrooms().size());
        assertEquals(2, dm.getClassrooms().get(0).getCapacity());
        assertEquals(2, dm.getCourses().size());
        assertEquals(3, dm.getStudents().size());
        Course c1 = dm.getCourses().get(0);
        assertEquals("CourseCode_01", c1.getCourseCode());
        assertEquals(3, c1.getStudentCount());
        assertEquals(1, dm.getCourses().get(1).getStudentCount());
        Student s1 = dm.getStudents().get(0);
        assertEquals(2, s1.getCourses().size());
        assertEquals(2, dm.getExamPeriod().getNumberOfDays());
        assertEquals(3, dm.getExamPeriod().getSlotsPerDay());
        assertEquals(LocalTime.of(13, 0), dm.getExamPeriod().getSlotStartTimes().get(1));
    }

    @Test
    void savingTwiceDoesNotCreateDuplicates() throws Exception {
        fillData();
        db.saveAllData(dm);
        db.saveAllData(dm);
        assertEquals(2, count("classrooms"));
        assertEquals(2, count("courses"));
        assertEquals(3, count("students"));
        assertEquals(4, count("enrollments"));
        assertEquals(1, count("exam_periods"));
        assertEquals(6, count("time_slots"));
    }

    @Test
    void changedAndRemovedItemsAreSynchronised() throws Exception {
        fillData();
        db.saveAllData(dm);

        dm.setClassrooms(List.of(new Classroom("Classroom_01", 30)));
        Course c2 = dm.getCourses().get(1);
        dm.setCourses(List.of(dm.getCourses().get(0)));
        dm.setStudents(List.of(dm.getStudents().get(0), dm.getStudents().get(1)));
        db.saveAllData(dm);

        assertEquals(1, count("classrooms"));
        assertEquals(1, count("courses"));
        assertEquals(3, count("enrollments")); // 3 registrations of the first course; 003 is still registered
        resetDataManager();
        db.loadAllData(dm);
        assertEquals(30, dm.getClassrooms().get(0).getCapacity());
        assertNotNull(c2);
    }

    @Test
    void examPeriodChangeAddsRowAndRemovesUnusedOldRow() throws Exception {
        fillData();
        db.saveAllData(dm);
        dm.setExamPeriod(period(5));
        db.saveAllData(dm);

        assertEquals(1, count("exam_periods"));
        assertEquals(15, count("time_slots"));
        resetDataManager();
        db.loadAllData(dm);
        assertEquals(5, dm.getExamPeriod().getNumberOfDays());
    }

    @Test
    void scheduleRoundTripKeepsRoomsSeatingAndFlag() {
        fillData();
        db.saveAllData(dm);
        Schedule schedule = buildSchedule();
        schedule.setOutdated(true);
        db.saveSchedule(schedule);

        resetDataManager();
        db.loadAllData(dm);
        Schedule loaded = db.loadSchedule(dm);

        assertNotNull(loaded);
        assertTrue(loaded.isOutdated());
        assertEquals(2, loaded.getExams().size());
        Course c1 = dm.getCourses().get(0);
        Exam e1 = loaded.getExamByCourse(c1);
        assertEquals(new TimeSlot(1, 1, LocalTime.of(9, 0)), e1.getTimeSlot());
        assertEquals(LocalTime.of(9, 0), e1.getTimeSlot().getStartTime());
        assertEquals(List.of(dm.getClassrooms().get(0), dm.getClassrooms().get(1)), e1.getClassrooms());
        assertEquals(3, e1.getSeating().size());
        Student s3 = dm.getStudents().get(2);
        assertEquals("Classroom_02", e1.getClassroomOf(s3).getName());
        Exam e2 = loaded.getExamByCourse(dm.getCourses().get(1));
        assertEquals(2, e2.getTimeSlot().getDay());
        assertEquals(3, e2.getTimeSlot().getSlotNumber());
    }

    @Test
    void savingScheduleAgainReplacesTheOldOne() throws Exception {
        fillData();
        db.saveAllData(dm);
        db.saveSchedule(buildSchedule());
        db.saveSchedule(buildSchedule());

        assertEquals(1, count("schedules"));
        assertEquals(2, count("exams"));
        assertEquals(4, count("exam_seating"));
    }

    @Test
    void outdatedFlagIsStoredWithTheData() {
        fillData();
        db.saveAllData(dm);
        Schedule schedule = buildSchedule();
        db.saveSchedule(schedule);
        dm.setCurrentSchedule(schedule);

        dm.markScheduleOutdated();
        db.saveAllData(dm);

        assertTrue(db.loadSchedule(dm).isOutdated());
    }

    @Test
    void discardedScheduleIsDeletedSoRemovedClassroomDoesNotBlock() throws Exception {
        fillData();
        db.saveAllData(dm);
        Schedule schedule = buildSchedule();
        db.saveSchedule(schedule);
        dm.setCurrentSchedule(schedule);

        dm.setClassrooms(List.of(dm.getClassrooms().get(0))); // Classroom_02 is used by exams
        dm.markScheduleOutdated(); // discards the schedule
        assertNull(dm.getCurrentSchedule());
        db.saveAllData(dm);

        assertEquals(0, count("schedules"));
        assertEquals(1, count("classrooms"));
        assertNull(db.loadSchedule(dm));
    }

    @Test
    void oldScheduleKeepsItsPeriodWhenThePeriodChanges() throws Exception {
        fillData();
        db.saveAllData(dm);
        Schedule schedule = buildSchedule();
        db.saveSchedule(schedule);
        dm.setCurrentSchedule(schedule);

        dm.setExamPeriod(period(4));
        dm.markScheduleOutdated();
        db.saveAllData(dm);

        assertEquals(2, count("exam_periods"));
        Schedule loaded = db.loadSchedule(dm);
        assertEquals(2, loaded.getExamPeriod().getNumberOfDays());
        resetDataManagerKeepingNothing();
        db.loadAllData(dm);
        assertEquals(4, dm.getExamPeriod().getNumberOfDays());
    }

    private void resetDataManagerKeepingNothing() {
        resetDataManager();
    }

    @Test
    void loadScheduleReturnsNullWhenNothingIsStored() {
        fillData();
        db.saveAllData(dm);
        assertNull(db.loadSchedule(dm));
    }

    @Test
    void failedWriteRollsBackEverything() throws Exception {
        fillData();
        db.saveAllData(dm);
        Schedule schedule = buildSchedule();
        db.saveSchedule(schedule);

        // A schedule that refers to a course which is not stored must be refused as a whole.
        Schedule bad = new Schedule(dm.getExamPeriod());
        bad.addExam(new Exam(new Course("Unknown"), new TimeSlot(1, 2, LocalTime.of(13, 0)),
                List.of(dm.getClassrooms().get(0))));
        assertThrows(DatabaseException.class, () -> db.saveSchedule(bad));

        assertEquals(1, count("schedules"));
        assertEquals(2, count("exams"));
    }

    @Test
    void damagedFileIsReportedAndNotOverwritten() throws Exception {
        Path broken = tempDir.resolve("broken.db");
        byte[] garbage = "this is not a sqlite database file, just some text".repeat(20).getBytes();
        Files.write(broken, garbage);
        DatabaseManager manager = new DatabaseManager(broken.toString());

        assertThrows(DatabaseException.class, manager::initializeDatabase);
        assertFalse(manager.isAvailable());

        fillData();
        manager.saveAllData(dm); // does nothing
        manager.saveSchedule(buildSchedule());
        assertNull(manager.loadSchedule(dm));
        assertTrue(java.util.Arrays.equals(garbage, Files.readAllBytes(broken)));
    }

    @Test
    void dataSurvivesANewManagerOnTheSameFile() {
        fillData();
        db.saveAllData(dm);
        db.saveSchedule(buildSchedule());
        resetDataManager();

        DatabaseManager second = new DatabaseManager(dbFile.toString());
        second.initializeDatabase();
        second.loadAllData(dm);

        assertEquals(3, dm.getStudents().size());
        assertNotNull(second.loadSchedule(dm));
    }
}