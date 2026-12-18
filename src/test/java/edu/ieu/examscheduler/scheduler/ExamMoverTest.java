package edu.ieu.examscheduler.scheduler;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamMoverTest {

    private ExamMover mover;
    private Schedule schedule;
    private Exam math;
    private Exam physics;
    private Exam chemistry;
    private Classroom roomA;
    private Classroom roomB;
    private List<TimeSlot> slots;

    private Course course(String code, Student... students) {
        Course c = new Course(code);
        for (Student s : students) {
            c.addStudent(s);
            s.addCourse(c);
        }
        return c;
    }

    @BeforeEach
    void setUp() {
        mover = new ExamMover();
        ExamPeriod period = new ExamPeriod(2, 4, List.of(LocalTime.of(9, 0), LocalTime.of(11, 0),
                LocalTime.of(13, 0), LocalTime.of(15, 0)));
        schedule = new Schedule(period);
        slots = period.generateTimeSlots();   // index 0..3 = day 1, 4..7 = day 2

        Student s1 = new Student("Std_ID_001");
        Student s2 = new Student("Std_ID_002");
        roomA = new Classroom("Classroom_A", 10);
        roomB = new Classroom("Classroom_B", 10);

        math = new Exam(course("MATH", s1), slots.get(0), List.of(roomA));
        physics = new Exam(course("PHYS", s1), slots.get(2), List.of(roomA));
        chemistry = new Exam(course("CHEM", s2), slots.get(1), List.of(roomB));
        schedule.addExam(math);
        schedule.addExam(physics);
        schedule.addExam(chemistry);
    }

    @Test
    void validMoveIsApplied() {
        ExamMover.MoveResult result = mover.move(schedule, math, slots.get(4), List.of(roomA));
        assertTrue(result.isMoved());
        assertEquals(slots.get(4), math.getTimeSlot());
        assertEquals(List.of(roomA), math.getClassrooms());
        assertFalse(math.getSeating().isEmpty());
    }

    @Test
    void sameSlotForStudentsOfAnotherExamIsRejectedAndExamStaysUnchanged() {
        ExamMover.MoveResult result = mover.move(schedule, math, slots.get(2), List.of(roomB));
        assertFalse(result.isMoved());
        assertFalse(result.getReasons().isEmpty());
        assertEquals(slots.get(0), math.getTimeSlot());
        assertEquals(List.of(roomA), math.getClassrooms());
    }

    @Test
    void consecutiveSlotForSameStudentIsRejected() {
        assertFalse(mover.move(schedule, math, slots.get(1), List.of(roomA)).isMoved());
    }

    @Test
    void classroomAlreadyUsedInThatSlotIsRejected() {
        assertFalse(mover.move(schedule, chemistry, slots.get(2), List.of(roomA)).isMoved());
        assertEquals(slots.get(1), chemistry.getTimeSlot());
    }

    @Test
    void tooSmallClassroomIsRejected() {
        Classroom tiny = new Classroom("Tiny", 0);
        assertFalse(mover.move(schedule, math, slots.get(4), List.of(tiny)).isMoved());
    }

    @Test
    void slotOutsideExamPeriodIsRejected() {
        TimeSlot outside = new TimeSlot(9, 1, LocalTime.of(9, 0));
        assertFalse(mover.move(schedule, math, outside, List.of(roomA)).isMoved());
    }

    @Test
    void emptyClassroomListIsRejected() {
        assertFalse(mover.move(schedule, math, slots.get(4), List.of()).isMoved());
    }
}
