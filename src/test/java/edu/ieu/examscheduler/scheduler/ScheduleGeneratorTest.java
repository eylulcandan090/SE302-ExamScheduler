package edu.ieu.examscheduler.scheduler;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleGeneratorTest {

    private final ScheduleGenerator generator = new ScheduleGenerator();

    private ExamPeriod period(int days, int slots) {
        List<LocalTime> times = new ArrayList<>();
        for (int i = 0; i < slots; i++) {
            times.add(LocalTime.of(9 + 2 * i, 0));
        }
        return new ExamPeriod(days, slots, times);
    }

    private Course course(String code, List<Student> students) {
        Course c = new Course(code);
        for (Student s : students) {
            c.addStudent(s);
            s.addCourse(c);
        }
        return c;
    }

    private List<Student> students(String prefix, int count) {
        List<Student> list = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            list.add(new Student(prefix + i));
        }
        return list;
    }

    @Test
    void generatesValidScheduleForSmallData() {
        List<Student> all = students("S", 30);
        List<Course> courses = List.of(
                course("C1", all.subList(0, 20)),
                course("C2", all.subList(10, 30)),
                course("C3", all.subList(0, 10)));
        List<Classroom> rooms = List.of(new Classroom("R1", 25), new Classroom("R2", 15));

        Schedule s = generator.generateSchedule(period(2, 3), courses, rooms);

        assertNotNull(s);
        assertEquals(3, s.getExams().size());
        assertTrue(new ConstraintValidator().validateSchedule(s).isEmpty());
        assertTrue(generator.getReport().isEmpty());
    }

    @Test
    void largeCourseIsSplitLargestRoomFirst() {
        Classroom small = new Classroom("Small", 20);
        Classroom large = new Classroom("Large", 50);
        Classroom medium = new Classroom("Medium", 40);
        Course big = course("BIG", students("S", 80));

        Schedule s = generator.generateSchedule(period(1, 1), List.of(big), List.of(small, large, medium));

        assertNotNull(s);
        Exam exam = s.getExamByCourse(big);
        assertEquals(List.of(large, medium), exam.getClassrooms());
        assertEquals(80, exam.getSeating().size());
    }

    @Test
    void examsAreSpreadOverDays() {
        List<Course> courses = new ArrayList<>();
        for (int i = 1; i <= 4; i++) {
            courses.add(course("C" + i, students("S" + i + "_", 10)));
        }
        Schedule s = generator.generateSchedule(period(4, 3), courses, List.of(new Classroom("R1", 40)));

        assertNotNull(s);
        for (int day = 1; day <= 4; day++) {
            assertEquals(1, s.getExamsByDay(day).size());
        }
    }

    @Test
    void reportsMissingSeats() {
        Course big = course("BIG", students("S", 100));
        Schedule s = generator.generateSchedule(period(3, 3), List.of(big), List.of(new Classroom("R1", 40)));

        assertNull(s);
        assertFalse(generator.getReport().isEmpty());
        assertTrue(generator.getReport().get(0).contains("BIG"));
    }

    @Test
    void reportsTooFewDaysForSharedStudents() {
        Student shared = new Student("Std_ID_001");
        List<Course> courses = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            courses.add(course("C" + i, List.of(shared)));
        }
        Schedule s = generator.generateSchedule(period(2, 3), courses, List.of(new Classroom("R1", 40)));

        assertNull(s);
        String report = String.join(" ", generator.getReport());
        assertTrue(report.contains("at least 3 days"));
        assertTrue(report.contains("Suggestion"));
    }

    @Test
    void sampleDataNeedsTenDaysWithThreeSlots() throws IOException, URISyntaxException {
        List<Course> courses = loadSampleCourses();
        List<Classroom> rooms = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            rooms.add(new Classroom(String.format("Classroom_%02d", i), 40));
        }

        assertNull(generator.generateSchedule(period(5, 3), courses, rooms));
        assertTrue(String.join(" ", generator.getReport()).contains("at least 10 days"));

        long start = System.currentTimeMillis();
        Schedule s = generator.generateSchedule(period(10, 3), courses, rooms);
        long elapsed = System.currentTimeMillis() - start;

        assertNotNull(s);
        assertTrue(new ConstraintValidator().validateSchedule(s).isEmpty());
        assertTrue(elapsed < 10_000, "NFR6: must finish in under 10 seconds");
    }

    private List<Course> loadSampleCourses() throws IOException, URISyntaxException {
        Path file = Path.of(getClass().getResource("/csv/sampleData_AllAttendanceLists.csv").toURI());
        Map<String, Student> students = new HashMap<>();
        List<Course> courses = new ArrayList<>();
        Course current = null;
        Pattern id = Pattern.compile("Std_ID_\\d+");
        for (String line : Files.readAllLines(file)) {
            line = line.strip();
            if (line.startsWith("CourseCode")) {
                current = new Course(line);
                courses.add(current);
            } else if (current != null) {
                Matcher m = id.matcher(line);
                while (m.find()) {
                    Student st = students.computeIfAbsent(m.group(), Student::new);
                    current.addStudent(st);
                    st.addCourse(current);
                }
            }
        }
        return courses;
    }
}