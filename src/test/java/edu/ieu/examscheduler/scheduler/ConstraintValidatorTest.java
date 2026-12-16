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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConstraintValidatorTest {

    private ConstraintValidator validator;
    private Schedule schedule;
    private Student shared;
    private Course math;
    private Course physics;
    private Course chemistry;
    private Classroom roomA;
    private Classroom roomB;

    @BeforeEach
    void setUp() {
        validator = new ConstraintValidator();
        ExamPeriod period = new ExamPeriod(2, 5, List.of(LocalTime.of(9, 0), LocalTime.of(11, 0),
                LocalTime.of(13, 0), LocalTime.of(15, 0), LocalTime.of(17, 0)));
        schedule = new Schedule(period);

        shared = new Student("Std_ID_001");
        math = course("MATH", shared);
        physics = course("PHYS", shared);
        chemistry = course("CHEM", shared);
        roomA = new Classroom("Classroom_A", 30);
        roomB = new Classroom("Classroom_B", 30);
    }

    private Course course(String code, Student... students) {
        Course c = new Course(code);
        for (Student s : students) {
            c.addStudent(s);
            s.addCourse(c);
        }
        return c;
    }

    private TimeSlot slot(int day, int number) {
        return new TimeSlot(day, number, LocalTime.of(7 + 2 * number, 0));
    }

    @Test
    void sameSlotWithSharedStudentIsConflict() {
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        Exam e = new Exam(physics, slot(1, 1), List.of(roomB));
        assertTrue(validator.hasStudentConflict(e, schedule));
        assertFalse(validator.isValidAssignment(e, schedule));
    }

    @Test
    void consecutiveSlotsSameDayAreRejected() {
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        Exam e = new Exam(physics, slot(1, 2), List.of(roomA));
        assertTrue(validator.hasConsecutiveExam(e, schedule));
    }

    @Test
    void lastSlotAndFirstSlotOfNextDayAreNotConsecutive() {
        schedule.addExam(new Exam(math, slot(1, 5), List.of(roomA)));
        Exam e = new Exam(physics, slot(2, 1), List.of(roomA));
        assertFalse(validator.hasConsecutiveExam(e, schedule));
        assertTrue(validator.isValidAssignment(e, schedule));
    }

    @Test
    void thirdExamOnSameDayExceedsLimit() {
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        schedule.addExam(new Exam(physics, slot(1, 3), List.of(roomA)));
        Exam e = new Exam(chemistry, slot(1, 5), List.of(roomA));
        assertTrue(validator.exceedsDailyLimit(e, schedule));
    }

    @Test
    void secondExamOnSameDayIsAllowed() {
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        Exam e = new Exam(physics, slot(1, 3), List.of(roomA));
        assertFalse(validator.exceedsDailyLimit(e, schedule));
    }

    @Test
    void sameRoomSameSlotIsConflict() {
        Course other = course("HIST", new Student("Std_ID_002"));
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        Exam e = new Exam(other, slot(1, 1), List.of(roomA));
        assertTrue(validator.hasClassroomConflict(e, schedule));
        e.assign(slot(1, 1), List.of(roomB));
        assertFalse(validator.hasClassroomConflict(e, schedule));
    }

    @Test
    void capacityMustCoverAllStudents() {
        Course big = new Course("BIG");
        for (int i = 0; i < 50; i++) {
            big.addStudent(new Student("Std_" + i));
        }
        assertFalse(validator.hasSufficientCapacity(new Exam(big, slot(1, 1), List.of(roomA))));
        assertTrue(validator.hasSufficientCapacity(new Exam(big, slot(1, 1), List.of(roomA, roomB))));
    }

    @Test
    void validateScheduleFindsUnseatedStudents() {
        schedule.addExam(new Exam(math, slot(1, 1), List.of(roomA)));
        assertFalse(validator.validateSchedule(schedule).isEmpty());

        schedule.getExamByCourse(math).assignSeat(shared, roomA);
        assertTrue(validator.validateSchedule(schedule).isEmpty());
    }
}