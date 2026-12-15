package edu.ieu.examscheduler.Database;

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


import edu.ieu.examscheduler.data.DataManager;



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

    public void saveSchedule(Schedule s) {
        if (!available) {
            return;
        }
        inTransaction("The schedule could not be saved", c -> {
            if (s == null) {
                execute(c, "DELETE FROM schedules");
                return;
            }
            int periodId = findOrInsertPeriod(c, s.getExamPeriod());
            execute(c, "INSERT INTO schedules (period_id, is_outdated) VALUES (?, ?)",
                    periodId, s.isOutdated() ? 1 : 0);
            int scheduleId = lastInsertId(c);

            try (PreparedStatement examStmt = c.prepareStatement(
                    "INSERT INTO exams (schedule_id, course_code, slot_id) VALUES (?, ?, ?)");
                 PreparedStatement roomStmt = c.prepareStatement(
                         "INSERT INTO exam_classrooms (exam_id, classroom_name) VALUES (?, ?)");
                 PreparedStatement seatStmt = c.prepareStatement(
                         "INSERT INTO exam_seating (exam_id, student_id, classroom_name) VALUES (?, ?, ?)")) {
                for (Exam exam : s.getExams()) {
                    TimeSlot t = exam.getTimeSlot();
                    if (t == null) {
                        continue;
                    }
                    Integer slotId = queryInteger(c,
                            "SELECT slot_id FROM time_slots WHERE period_id = ? AND day = ? AND slot_number = ?",
                            periodId, t.getDay(), t.getSlotNumber());
                    if (slotId == null) {
                        throw new DatabaseException("The time slot " + t + " of the exam of "
                                + exam.getCourse() + " is not part of the exam period.");
                    }
                    examStmt.setInt(1, scheduleId);
                    examStmt.setString(2, exam.getCourse().getCourseCode());
                    examStmt.setInt(3, slotId);
                    examStmt.executeUpdate();
                    int examId = lastInsertId(c);

                    for (Classroom room : exam.getClassrooms()) {
                        roomStmt.setInt(1, examId);
                        roomStmt.setString(2, room.getName());
                        roomStmt.addBatch();
                    }
                    roomStmt.executeBatch();

                    for (Map.Entry<Student, Classroom> seat : exam.getSeating().entrySet()) {
                        seatStmt.setInt(1, examId);
                        seatStmt.setString(2, seat.getKey().getStudentId());
                        seatStmt.setString(3, seat.getValue().getName());
                        seatStmt.addBatch();
                    }
                    seatStmt.executeBatch();
                }
            }
            execute(c, "DELETE FROM schedules WHERE schedule_id <> ?", scheduleId);
        });
    }

    /** Loads the schedule using the singleton {@link DataManager}. */
    public Schedule loadSchedule() {
        return loadSchedule(DataManager.getInstance());
    }

    /**
     * Returns the most recently stored schedule (highest schedule_id) with its outdated
     * flag, or {@code null} if none is stored. Courses, students and classrooms are taken
     * from the given DataManager, so call {@link #loadAllData(DataManager)} first.
     * The caller should check the result with {@code ConstraintValidator.validateSchedule}.
     */
    public Schedule loadSchedule(DataManager dm) {
        if (!available) {
            return null;
        }
        Map<String, Course> courses = new HashMap<>();
        for (Course course : dm.getCourses()) {
            courses.put(course.getCourseCode(), course);
        }
        Map<String, Student> students = new HashMap<>();
        for (Student student : dm.getStudents()) {
            students.put(student.getStudentId(), student);
        }
        Map<String, Classroom> rooms = new HashMap<>();
        for (Classroom room : dm.getClassrooms()) {
            rooms.put(room.getName(), room);
        }

        try (Connection c = open()) {
            c.setAutoCommit(false);
            int scheduleId;
            int periodId;
            boolean outdated;
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT schedule_id, period_id, is_outdated "
                         + "FROM schedules ORDER BY schedule_id DESC LIMIT 1")) {
                if (!rs.next()) {
                    return null;
                }
                scheduleId = rs.getInt(1);
                periodId = rs.getInt(2);
                outdated = rs.getInt(3) == 1;
            }
            ExamPeriod period = readPeriod(c, periodId);
            if (period == null) {
                throw new DatabaseException("The exam period of the stored schedule is missing.");
            }
            Schedule schedule = new Schedule(period);
            schedule.setOutdated(outdated);

            try (PreparedStatement examStmt = c.prepareStatement(
                    "SELECT e.exam_id, e.course_code, t.day, t.slot_number, t.start_time "
                            + "FROM exams e JOIN time_slots t ON t.slot_id = e.slot_id "
                            + "WHERE e.schedule_id = ? ORDER BY e.exam_id");
                 PreparedStatement roomStmt = c.prepareStatement(
                         "SELECT classroom_name FROM exam_classrooms WHERE exam_id = ? ORDER BY rowid");
                 PreparedStatement seatStmt = c.prepareStatement(
                         "SELECT student_id, classroom_name FROM exam_seating WHERE exam_id = ?")) {
                examStmt.setInt(1, scheduleId);
                try (ResultSet rs = examStmt.executeQuery()) {
                    while (rs.next()) {
                        int examId = rs.getInt(1);
                        Course course = require(courses, rs.getString(2), "course");
                        TimeSlot slot = new TimeSlot(rs.getInt(3), rs.getInt(4),
                                LocalTime.parse(rs.getString(5)));

                        List<Classroom> examRooms = new ArrayList<>();
                        roomStmt.setInt(1, examId);
                        try (ResultSet rr = roomStmt.executeQuery()) {
                            while (rr.next()) {
                                examRooms.add(require(rooms, rr.getString(1), "classroom"));
                            }
                        }
                        Exam exam = new Exam(course, slot, examRooms);

                        seatStmt.setInt(1, examId);
                        try (ResultSet rr = seatStmt.executeQuery()) {
                            while (rr.next()) {
                                exam.assignSeat(require(students, rr.getString(1), "student"),
                                        require(rooms, rr.getString(2), "classroom"));
                            }
                        }
                        schedule.addExam(exam);
                    }
                }
            }
            c.rollback(); // read only
            return schedule;
        } catch (SQLException | RuntimeException e) {
            if (e instanceof DatabaseException de) {
                throw de;
            }
            throw new DatabaseException("The schedule could not be loaded: " + e.getMessage(), e);
        }
    }

    private void syncClassrooms(Connection c, List<Classroom> desired) throws SQLException {
        Map<String, Integer> existing = new HashMap<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT name, capacity FROM classrooms")) {
            while (rs.next()) {
                existing.put(rs.getString(1), rs.getInt(2));
            }
        }
        Set<String> keep = new HashSet<>();
        try (PreparedStatement insert = c.prepareStatement(
                "INSERT INTO classrooms (name, capacity) VALUES (?, ?)");
             PreparedStatement update = c.prepareStatement(
                     "UPDATE classrooms SET capacity = ? WHERE name = ?")) {
            for (Classroom room : desired) {
                if (!keep.add(room.getName())) {
                    continue;
                }
                Integer old = existing.get(room.getName());
                if (old == null) {
                    insert.setString(1, room.getName());
                    insert.setInt(2, room.getCapacity());
                    insert.addBatch();
                } else if (old != room.getCapacity()) {
                    update.setInt(1, room.getCapacity());
                    update.setString(2, room.getName());
                    update.addBatch();
                }
            }
            insert.executeBatch();
            update.executeBatch();
        }
        deleteMissing(c, "DELETE FROM classrooms WHERE name = ?", existing.keySet(), keep);
    }

    private void syncCourses(Connection c, List<Course> desired) throws SQLException {
        Set<String> keep = new LinkedHashSet<>();
        for (Course course : desired) {
            keep.add(course.getCourseCode());
        }
        syncKeys(c, "courses", "course_code", keep);
    }

    private void syncStudents(Connection c, DataManager dm) throws SQLException {
        // Students that only appear in registrations are stored too (foreign key of enrollments).
        Set<String> keep = new LinkedHashSet<>();
        for (Student student : dm.getStudents()) {
            keep.add(student.getStudentId());
        }
        for (Course course : dm.getCourses()) {
            for (Student student : course.getRegisteredStudents()) {
                keep.add(student.getStudentId());
            }
        }
        syncKeys(c, "students", "student_id", keep);
    }

    private void syncKeys(Connection c, String table, String column, Set<String> keep) throws SQLException {
        Set<String> existing = new HashSet<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT " + column + " FROM " + table)) {
            while (rs.next()) {
                existing.add(rs.getString(1));
            }
        }
        try (PreparedStatement insert = c.prepareStatement(
                "INSERT INTO " + table + " (" + column + ") VALUES (?)")) {
            for (String key : keep) {
                if (!existing.contains(key)) {
                    insert.setString(1, key);
                    insert.addBatch();
                }
            }
            insert.executeBatch();
        }
        deleteMissing(c, "DELETE FROM " + table + " WHERE " + column + " = ?", existing, keep);
    }


    private void syncEnrollments(Connection c, List<Course> courses) throws SQLException {
        Set<Enrollment> desired = new LinkedHashSet<>();
        for (Course course : courses) {
            for (Student student : course.getRegisteredStudents()) {
                desired.add(new Enrollment(student.getStudentId(), course.getCourseCode()));
            }
        }
        Set<Enrollment> existing = new HashSet<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT student_id, course_code FROM enrollments")) {
            while (rs.next()) {
                existing.add(new Enrollment(rs.getString(1), rs.getString(2)));
            }
        }
        try (PreparedStatement insert = c.prepareStatement(
                "INSERT INTO enrollments (student_id, course_code) VALUES (?, ?)");
             PreparedStatement delete = c.prepareStatement(
                     "DELETE FROM enrollments WHERE student_id = ? AND course_code = ?")) {
            for (Enrollment e : desired) {
                if (!existing.contains(e)) {
                    insert.setString(1, e.studentId());
                    insert.setString(2, e.courseCode());
                    insert.addBatch();
                }
            }
            for (Enrollment e : existing) {
                if (!desired.contains(e)) {
                    delete.setString(1, e.studentId());
                    delete.setString(2, e.courseCode());
                    delete.addBatch();
                }
            }
            insert.executeBatch();
            delete.executeBatch();
        }
    }

    /**
     * The current exam period is the row with the highest period_id. A new row is added only
     * when the period differs from it. Older rows that no schedule refers to are deleted;
     * a schedule keeps the period it was generated with.
     */
    private void syncExamPeriod(Connection c, ExamPeriod period) throws SQLException {
        if (period == null) {
            return;
        }
        Integer maxId = queryInteger(c, "SELECT MAX(period_id) FROM exam_periods");
        if (maxId == null || !samePeriod(readPeriod(c, maxId), period)) {
            insertPeriod(c, period);
        }
        execute(c, "DELETE FROM exam_periods WHERE period_id <> (SELECT MAX(period_id) FROM exam_periods) "
                + "AND period_id NOT IN (SELECT period_id FROM schedules)");
    }

    private void deleteMissing(Connection c, String sql, Set<String> existing, Set<String> keep)
            throws SQLException {
        try (PreparedStatement delete = c.prepareStatement(sql)) {
            for (String key : existing) {
                if (!keep.contains(key)) {
                    delete.setString(1, key);
                    delete.addBatch();
                }
            }
            delete.executeBatch();
        }
    }

    private int findOrInsertPeriod(Connection c, ExamPeriod period) throws SQLException {
        List<Integer> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT period_id FROM exam_periods WHERE number_of_days = ? AND slots_per_day = ? "
                        + "ORDER BY period_id DESC")) {
            ps.setInt(1, period.getNumberOfDays());
            ps.setInt(2, period.getSlotsPerDay());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt(1));
                }
            }
        }
        for (int id : ids) {
            if (samePeriod(readPeriod(c, id), period)) {
                return id;
            }
        }
        return insertPeriod(c, period);
    }

    private int insertPeriod(Connection c, ExamPeriod period) throws SQLException {
        execute(c, "INSERT INTO exam_periods (number_of_days, slots_per_day) VALUES (?, ?)",
                period.getNumberOfDays(), period.getSlotsPerDay());
        int periodId = lastInsertId(c);
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO time_slots (period_id, day, slot_number, start_time) VALUES (?, ?, ?, ?)")) {
            for (TimeSlot t : period.generateTimeSlots()) {
                ps.setInt(1, periodId);
                ps.setInt(2, t.getDay());
                ps.setInt(3, t.getSlotNumber());
                ps.setString(4, t.getStartTime().format(TIME_FORMAT));
                ps.addBatch();
            }
            ps.executeBatch();
        }
        return periodId;
    }

    private ExamPeriod readPeriod(Connection c, int periodId) throws SQLException {
        int days;
        int slots;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT number_of_days, slots_per_day FROM exam_periods WHERE period_id = ?")) {
            ps.setInt(1, periodId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return null;
                }
                days = rs.getInt(1);
                slots = rs.getInt(2);
            }
        }
        List<LocalTime> times = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT start_time FROM time_slots WHERE period_id = ? AND day = 1 ORDER BY slot_number")) {
            ps.setInt(1, periodId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    times.add(LocalTime.parse(rs.getString(1)));
                }
            }
        }
        return new ExamPeriod(days, slots, times);
    }

    private static boolean samePeriod(ExamPeriod a, ExamPeriod b) {
        if (a == null || b == null) {
            return false;
        }
        if (a.getNumberOfDays() != b.getNumberOfDays() || a.getSlotsPerDay() != b.getSlotsPerDay()) {
            return false;
        }
        List<String> first = a.getSlotStartTimes().stream().map(t -> t.format(TIME_FORMAT)).toList();
        List<String> second = b.getSlotStartTimes().stream().map(t -> t.format(TIME_FORMAT)).toList();
        return first.equals(second);
    }

    private Connection open() throws SQLException {
        Connection c = DriverManager.getConnection("jdbc:sqlite:" + dbPath);
        try (Statement st = c.createStatement()) {
            st.execute("PRAGMA foreign_keys = ON;");
        } catch (SQLException e) {
            c.close();
            throw e;
        }
        return c;
    }

    private void inTransaction(String errorPrefix, SqlWork work) {
        try (Connection c = open()) {
            c.setAutoCommit(false);
            try {
                work.run(c);
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new DatabaseException(errorPrefix + ": " + describe(e), e);
        }
    }

    private static String describe(SQLException e) {
        String message = String.valueOf(e.getMessage());
        if (message.contains("SQLITE_FULL")) {
            return "the disk is full";
        }
        if (message.contains("SQLITE_BUSY") || message.contains("SQLITE_LOCKED")) {
            return "the database file is locked";
        }
        return message;
    }

    private static void execute(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            ps.executeUpdate();
        }
    }

    private static Integer queryInteger(Connection c, String sql, Object... params) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int value = rs.getInt(1);
                    return rs.wasNull() ? null : value;
                }
                return null;
            }
        }
    }

    private static int lastInsertId(Connection c) throws SQLException {
        Integer id = queryInteger(c, "SELECT last_insert_rowid()");
        return id == null ? -1 : id;
    }

    private static <T> T require(Map<String, T> map, String key, String kind) {
        T value = map.get(key);
        if (value == null) {
            throw new DatabaseException("The stored schedule refers to the unknown " + kind + " " + key + ".");
        }
        return value;
    }



}


