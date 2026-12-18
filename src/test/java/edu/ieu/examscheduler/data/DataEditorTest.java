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

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataEditorTest {

    private DataManager dm;
    private DataEditor editor;

    @BeforeEach
    void setUp() {
        dm = DataManager.getInstance();
        dm.setClassrooms(List.of());
        dm.setCourses(List.of());
        dm.setStudents(List.of());
        dm.setExamPeriod(null);
        dm.setCurrentSchedule(null);
        editor = new DataEditor(dm);

        editor.addClassroom("Room_A", 30);
        editor.addCourse("MATH");
        editor.addStudent("Std_1");
        editor.addRegistration("MATH", "Std_1");
    }

    @Test
    void addRejectsDuplicatesAndBadValues() {
        assertNotNull(editor.addClassroom("Room_A", 20));
        assertNotNull(editor.addClassroom("Room_B", 0));
        assertNotNull(editor.addCourse("  "));
        assertNotNull(editor.addStudent("Std_1"));
        assertEquals(1, dm.getClassrooms().size());
    }

    @Test
    void editClassroomCapacity() {
        assertNull(editor.editClassroomCapacity("Room_A", 45));
        assertEquals(45, editor.findClassroom("Room_A").getCapacity());
        assertNotNull(editor.editClassroomCapacity("Room_A", -3));
    }

    @Test
    void renameCourseKeepsRegistrations() {
        assertNull(editor.renameCourse("MATH", "MATH101"));
        Course c = editor.findCourse("MATH101");
        Student s = editor.findStudent("Std_1");
        assertNull(editor.findCourse("MATH"));
        assertTrue(c.getRegisteredStudents().contains(s));
        assertTrue(s.getCourses().contains(c));
    }

    @Test
    void renameStudentKeepsRegistrations() {
        assertNull(editor.renameStudent("Std_1", "Std_9"));
        Student s = editor.findStudent("Std_9");
        assertTrue(editor.findCourse("MATH").getRegisteredStudents().contains(s));
        assertEquals(1, editor.findCourse("MATH").getStudentCount());
    }

    @Test
    void deleteStudentRemovesRegistrations() {
        assertNull(editor.deleteStudent("Std_1"));
        assertEquals(0, editor.findCourse("MATH").getStudentCount());
        assertTrue(dm.getStudents().isEmpty());
    }

    @Test
    void addAndRemoveRegistration() {
        editor.addStudent("Std_2");
        assertNull(editor.addRegistration("MATH", "Std_2"));
        assertNotNull(editor.addRegistration("MATH", "Std_2"));
        assertEquals(2, editor.findCourse("MATH").getStudentCount());
        assertNull(editor.removeRegistration("MATH", "Std_2"));
        assertEquals(1, editor.findCourse("MATH").getStudentCount());
        assertFalse(editor.findStudent("Std_2").getCourses().contains(editor.findCourse("MATH")));
    }

    @Test
    void changeMarksScheduleOutdatedOrDiscardsIt() {
        ExamPeriod period = new ExamPeriod(1, 1, List.of(LocalTime.of(9, 0)));
        dm.setExamPeriod(period);
        Classroom room = editor.findClassroom("Room_A");
        Course math = editor.findCourse("MATH");
        Schedule schedule = new Schedule(period);
        Exam exam = new Exam(math, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(room));
        exam.assignSeat(editor.findStudent("Std_1"), room);
        schedule.addExam(exam);
        dm.setCurrentSchedule(schedule);

        editor.addStudent("Std_2");
        assertTrue(dm.getCurrentSchedule().isOutdated());

        assertTrue(editor.isClassroomInSchedule("Room_A"));
        editor.deleteClassroom("Room_A");
        assertNull(dm.getCurrentSchedule());
    }
}