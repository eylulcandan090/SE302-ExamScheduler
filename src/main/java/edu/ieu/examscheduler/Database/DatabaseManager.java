package edu.ieu.examscheduler.data;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * SQLite persistence of the Exam Scheduler (Design Document, Sections 2.2.8 and 2.3).
 *
 * <p>The database is a single file. Every operation opens its own connection and enables
 * {@code PRAGMA foreign_keys}, because SQLite applies that setting per connection.
 * All writes of one operation are made in one transaction: if one of them fails,
 * the transaction is rolled back and the stored data stays as it was.</p>
 *
 * <p>If {@link #initializeDatabase()} fails, the manager stays unavailable. In that state
 * {@link #saveAllData}, {@link #saveSchedule}, {@link #loadAllData} and {@link #loadSchedule}
 * do nothing, so the unreadable file is never overwritten in this session.</p>
 *
 * <p>Call {@link #saveAllData(DataManager)} before {@link #saveSchedule(Schedule)}:
 * the stored exams refer to courses, classrooms and students through foreign keys.</p>
 */
public class DatabaseManager {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm");

    private static final String[] SCHEMA = {
            "CREATE TABLE IF NOT EXISTS students (student_id TEXT PRIMARY KEY)",
            "CREATE TABLE IF NOT EXISTS courses (course_code TEXT PRIMARY KEY)",
            "CREATE TABLE IF NOT EXISTS enrollments ("
                    + "student_id TEXT NOT NULL, course_code TEXT NOT NULL, "
                    + "PRIMARY KEY (student_id, course_code), "
                    + "FOREIGN KEY (student_id) REFERENCES students (student_id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (course_code) REFERENCES courses (course_code) ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS classrooms ("
                    + "name TEXT PRIMARY KEY, capacity INTEGER NOT NULL CHECK (capacity > 0))",
            "CREATE TABLE IF NOT EXISTS exam_periods ("
                    + "period_id INTEGER PRIMARY KEY AUTOINCREMENT, "
                    + "number_of_days INTEGER NOT NULL CHECK (number_of_days > 0), "
                    + "slots_per_day INTEGER NOT NULL CHECK (slots_per_day > 0))",
            "CREATE TABLE IF NOT EXISTS time_slots ("
                    + "slot_id INTEGER PRIMARY KEY AUTOINCREMENT, period_id INTEGER NOT NULL, "
                    + "day INTEGER NOT NULL CHECK (day >= 1), "
                    + "slot_number INTEGER NOT NULL CHECK (slot_number >= 1), "
                    + "start_time TEXT NOT NULL, UNIQUE (period_id, day, slot_number), "
                    + "FOREIGN KEY (period_id) REFERENCES exam_periods (period_id) ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS schedules ("
                    + "schedule_id INTEGER PRIMARY KEY AUTOINCREMENT, period_id INTEGER NOT NULL, "
                    + "is_outdated INTEGER NOT NULL DEFAULT 0 CHECK (is_outdated IN (0, 1)), "
                    + "FOREIGN KEY (period_id) REFERENCES exam_periods (period_id) ON DELETE CASCADE)",
            "CREATE TABLE IF NOT EXISTS exams ("
                    + "exam_id INTEGER PRIMARY KEY AUTOINCREMENT, schedule_id INTEGER NOT NULL, "
                    + "course_code TEXT NOT NULL, slot_id INTEGER NOT NULL, "
                    + "UNIQUE (schedule_id, course_code), "
                    + "FOREIGN KEY (schedule_id) REFERENCES schedules (schedule_id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (course_code) REFERENCES courses (course_code) ON DELETE CASCADE, "
                    + "FOREIGN KEY (slot_id) REFERENCES time_slots (slot_id) ON DELETE NO ACTION)",
            "CREATE TABLE IF NOT EXISTS exam_classrooms ("
                    + "exam_id INTEGER NOT NULL, classroom_name TEXT NOT NULL, "
                    + "PRIMARY KEY (exam_id, classroom_name), "
                    + "FOREIGN KEY (exam_id) REFERENCES exams (exam_id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (classroom_name) REFERENCES classrooms (name) ON DELETE RESTRICT)",
            "CREATE TABLE IF NOT EXISTS exam_seating ("
                    + "exam_id INTEGER NOT NULL, student_id TEXT NOT NULL, classroom_name TEXT NOT NULL, "
                    + "PRIMARY KEY (exam_id, student_id), "
                    + "FOREIGN KEY (exam_id) REFERENCES exams (exam_id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (student_id) REFERENCES students (student_id) ON DELETE CASCADE, "
                    + "FOREIGN KEY (exam_id, classroom_name) "
                    + "REFERENCES exam_classrooms (exam_id, classroom_name) ON DELETE CASCADE)"
    };

    private record Enrollment(String studentId, String courseCode) {
    }

    @FunctionalInterface
    private interface SqlWork {
        void run(Connection c) throws SQLException;
    }

    private final String dbPath;
    private boolean available;


    public DatabaseManager() {
        this(defaultDbPath());
    }

    public DatabaseManager(String dbPath) {
        if (dbPath == null || dbPath.isBlank()) {
            throw new IllegalArgumentException("The database path must not be empty.");
        }
        this.dbPath = dbPath;
    }

    /** {@code %APPDATA%\ExamScheduler\examscheduler.db}, or a folder in the home directory. */
    public static String defaultDbPath() {
        String appData = System.getenv("APPDATA");
        Path dir = (appData != null && !appData.isBlank())
                ? Path.of(appData, "ExamScheduler")
                : Path.of(System.getProperty("user.home"), ".examscheduler");
        return dir.resolve("examscheduler.db").toString();
    }

    public String getDbPath() {
        return dbPath;
    }

    /** Returns true after a successful {@link #initializeDatabase()}. */
    public boolean isAvailable() {
        return available;
    }

    // ------------------------------------------------------------------ initialization

    /**
     * Opens the database file and creates the tables if they do not exist.
     * A damaged file is neither deleted nor overwritten.
     *
     * @throws DatabaseException if the file cannot be opened; the manager stays unavailable
     */
    public void initializeDatabase() {
        available = false;
        try {
            Path parent = Path.of(dbPath).toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            try (Connection c = open()) {
                c.setAutoCommit(false);
                try (Statement st = c.createStatement()) {
                    for (String ddl : SCHEMA) {
                        st.execute(ddl);
                    }
                    c.commit();
                } catch (SQLException e) {
                    c.rollback();
                    throw e;
                }
            }
            available = true;
        } catch (IOException | SQLException e) {
            throw new DatabaseException("The database could not be opened: " + e.getMessage(), e);
        }
    }


    public void saveAllData(DataManager dm) {
        if (!available) {
            return;
        }
        inTransaction("The data could not be saved", c -> {
            Schedule schedule = dm.getCurrentSchedule();
            if (schedule == null) {
                execute(c, "DELETE FROM schedules");
            } else {
                execute(c, "UPDATE schedules SET is_outdated = ? "
                                + "WHERE schedule_id = (SELECT MAX(schedule_id) FROM schedules)",
                        schedule.isOutdated() ? 1 : 0);
            }
            syncClassrooms(c, dm.getClassrooms());
            syncCourses(c, dm.getCourses());
            syncStudents(c, dm);
            syncEnrollments(c, dm.getCourses());
            syncExamPeriod(c, dm.getExamPeriod());
        });
    }

    /**
     * Reads classrooms, courses, students, registrations and the exam period in one read
     * transaction and stores them in the DataManager. The DataManager is changed only
     * after everything has been read successfully. The current schedule is not touched.
     */
    public void loadAllData(DataManager dm) {
        if (!available) {
            return;
        }
        List<Classroom> classrooms = new ArrayList<>();
        Map<String, Course> courses = new HashMap<>();
        List<Course> courseList = new ArrayList<>();
        Map<String, Student> students = new HashMap<>();
        List<Student> studentList = new ArrayList<>();
        ExamPeriod period;
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try (Statement st = c.createStatement()) {
                try (ResultSet rs = st.executeQuery("SELECT name, capacity FROM classrooms ORDER BY name")) {
                    while (rs.next()) {
                        classrooms.add(new Classroom(rs.getString(1), rs.getInt(2)));
                    }
                }
                try (ResultSet rs = st.executeQuery("SELECT course_code FROM courses ORDER BY course_code")) {
                    while (rs.next()) {
                        Course course = new Course(rs.getString(1));
                        courses.put(course.getCourseCode(), course);
                        courseList.add(course);
                    }
                }
                try (ResultSet rs = st.executeQuery("SELECT student_id FROM students ORDER BY student_id")) {
                    while (rs.next()) {
                        Student student = new Student(rs.getString(1));
                        students.put(student.getStudentId(), student);
                        studentList.add(student);
                    }
                }
                try (ResultSet rs = st.executeQuery(
                        "SELECT student_id, course_code FROM enrollments ORDER BY course_code, student_id")) {
                    while (rs.next()) {
                        Student student = students.get(rs.getString(1));
                        Course course = courses.get(rs.getString(2));
                        if (student != null && course != null) {
                            course.addStudent(student);
                            student.addCourse(course);
                        }
                    }
                }
                Integer periodId = queryInteger(c, "SELECT MAX(period_id) FROM exam_periods");
                period = periodId == null ? null : readPeriod(c, periodId);
            }
            c.rollback(); // read only
        } catch (SQLException | IllegalArgumentException e) {
            throw new DatabaseException("The data could not be loaded: " + e.getMessage(), e);
        }
        dm.setClassrooms(classrooms);
        dm.setCourses(courseList);
        dm.setStudents(studentList);
        dm.setExamPeriod(period);
    }








    }


