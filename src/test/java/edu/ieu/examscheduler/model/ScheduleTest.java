package edu.ieu.examscheduler.model;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduleTest {

    private ExamPeriod period;
    private Schedule schedule;
    private TimeSlot day1Slot1;
    private TimeSlot day1Slot2;
    private TimeSlot day2Slot1;
    private Classroom roomA;
    private Classroom roomB;

    @BeforeEach
    void setUp() {
        period = new ExamPeriod(3, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0)));
        schedule = new Schedule(period);
        day1Slot1 = new TimeSlot(1, 1, LocalTime.of(9, 0));
        day1Slot2 = new TimeSlot(1, 2, LocalTime.of(13, 0));
        day2Slot1 = new TimeSlot(2, 1, LocalTime.of(9, 0));
        roomA = new Classroom("M101", 40);
        roomB = new Classroom("M102", 60);
    }

    @Test
    void constructorRejectsNullExamPeriod() {
        assertThrows(IllegalArgumentException.class, () -> new Schedule(null));
    }

    @Test
    void initialStateIsEmptyAndNotOutdated() {
        assertSame(period, schedule.getExamPeriod());
        assertTrue(schedule.getExams().isEmpty());
        assertFalse(schedule.isOutdated());
    }

    @Test
    void outdatedFlagCanBeToggled() {
        assertFalse(schedule.isOutdated());
        schedule.setOutdated(true);
        assertTrue(schedule.isOutdated());
        schedule.setOutdated(false);
        assertFalse(schedule.isOutdated());
    }

    @Test
    void addExamRejectsNullAndReplacesDuplicateCourse() {
        assertThrows(IllegalArgumentException.class, () -> schedule.addExam(null));

        Course se302 = new Course("SE302");
        Exam original = new Exam(se302, day1Slot1, List.of(roomA));
        Exam replacement = new Exam(new Course("SE302"), day2Slot1, List.of(roomB));

        schedule.addExam(original);
        assertEquals(1, schedule.getExams().size());
        assertSame(original, schedule.getExamByCourse(se302));

        schedule.addExam(replacement);
        assertEquals(1, schedule.getExams().size());
        assertSame(replacement, schedule.getExamByCourse(se302));
        assertEquals(day2Slot1, schedule.getExamByCourse(se302).getTimeSlot());
    }

    @Test
    void getExamsReturnsUnmodifiableList() {
        schedule.addExam(new Exam(new Course("SE302")));
        List<Exam> exams = schedule.getExams();
        assertThrows(UnsupportedOperationException.class, () -> exams.add(new Exam(new Course("SE301"))));
    }

    @Test
    void getExamByCourseHandlesMatchMissingAndNull() {
        Course c1 = new Course("SE302");
        Course c2 = new Course("CS101");
        Exam e1 = new Exam(c1, day1Slot1, List.of(roomA));
        schedule.addExam(e1);

        assertSame(e1, schedule.getExamByCourse(new Course("SE302")));
        assertNull(schedule.getExamByCourse(c2));
        assertNull(schedule.getExamByCourse(null));
    }

    @Test
    void getExamsByClassroomFiltersAndSortsByDayAndSlot() {
        Course c1 = new Course("SE301");
        Course c2 = new Course("SE302");
        Course c3 = new Course("SE303");
        Course c4 = new Course("SE304");

        Exam eDay2 = new Exam(c1, day2Slot1, List.of(roomA));
        Exam eDay1Slot2 = new Exam(c2, day1Slot2, List.of(roomB, roomA));
        Exam eDay1Slot1 = new Exam(c3, day1Slot1, List.of(roomA));
        Exam eUnscheduled = new Exam(c4, null, List.of(roomA));
        Exam eOtherRoom = new Exam(new Course("SE305"), day1Slot1, List.of(roomB));

        schedule.addExam(eDay2);
        schedule.addExam(eUnscheduled);
        schedule.addExam(eDay1Slot2);
        schedule.addExam(eDay1Slot1);
        schedule.addExam(eOtherRoom);

        List<Exam> roomAExams = schedule.getExamsByClassroom(new Classroom("M101", 40));
        assertEquals(List.of(eDay1Slot1, eDay1Slot2, eDay2, eUnscheduled), roomAExams);

        assertTrue(schedule.getExamsByClassroom(new Classroom("M999", 20)).isEmpty());
        assertTrue(schedule.getExamsByClassroom(null).isEmpty());
    }

    @Test
    void getExamsByStudentFiltersByCourseEnrollmentAndSortsByDayAndSlot() {
        Student alice = new Student("S001");
        Student bob = new Student("S002");

        Course c1 = new Course("SE301");
        c1.addStudent(alice);

        Course c2 = new Course("SE302");
        c2.addStudent(alice);
        c2.addStudent(bob);

        Course c3 = new Course("SE303");
        c3.addStudent(bob);

        Course c4 = new Course("SE304");
        c4.addStudent(alice);

        Exam e1 = new Exam(c1, day2Slot1, List.of(roomA));
        Exam e2 = new Exam(c2, day1Slot1, List.of(roomA, roomB));
        Exam e3 = new Exam(c3, day1Slot2, List.of(roomB));
        Exam e4 = new Exam(c4);

        schedule.addExam(e1);
        schedule.addExam(e4);
        schedule.addExam(e2);
        schedule.addExam(e3);

        List<Exam> aliceExams = schedule.getExamsByStudent(new Student("S001"));
        assertEquals(List.of(e2, e1, e4), aliceExams);

        List<Exam> bobExams = schedule.getExamsByStudent(bob);
        assertEquals(List.of(e2, e3), bobExams);

        assertTrue(schedule.getExamsByStudent(new Student("S999")).isEmpty());
        assertTrue(schedule.getExamsByStudent(null).isEmpty());
    }

    @Test
    void getExamsByDayFiltersAndSortsBySlotAscending() {
        Exam eDay1Slot2 = new Exam(new Course("SE302"), day1Slot2, List.of(roomA));
        Exam eDay1Slot1 = new Exam(new Course("SE301"), day1Slot1, List.of(roomA));
        Exam eDay2Slot1 = new Exam(new Course("SE303"), day2Slot1, List.of(roomB));
        Exam eUnscheduled = new Exam(new Course("SE304"));

        schedule.addExam(eDay1Slot2);
        schedule.addExam(eDay2Slot1);
        schedule.addExam(eUnscheduled);
        schedule.addExam(eDay1Slot1);

        assertEquals(List.of(eDay1Slot1, eDay1Slot2), schedule.getExamsByDay(1));
        assertEquals(List.of(eDay2Slot1), schedule.getExamsByDay(2));
        assertTrue(schedule.getExamsByDay(3).isEmpty());
    }

    @Test
    void helperMethodsRemoveQueryByTimeSlotAndClearWorkCorrectly() {
        Course c1 = new Course("SE301");
        Course c2 = new Course("SE302");
        Exam e1 = new Exam(c1, day1Slot1, List.of(roomA));
        Exam e2 = new Exam(c2, day1Slot1, List.of(roomB));

        schedule.addExam(e1);
        schedule.addExam(e2);

        assertEquals(List.of(e1, e2), schedule.getExamsByTimeSlot(day1Slot1));
        assertTrue(schedule.getExamsByTimeSlot(day2Slot1).isEmpty());
        assertTrue(schedule.getExamsByTimeSlot(null).isEmpty());

        assertTrue(schedule.removeExam(e1));
        assertFalse(schedule.removeExam(e1));
        assertFalse(schedule.removeExam(null));
        assertEquals(1, schedule.getExams().size());

        assertTrue(schedule.removeExamByCourse(new Course("SE302")));
        assertFalse(schedule.removeExamByCourse(c2));
        assertFalse(schedule.removeExamByCourse(null));
        assertTrue(schedule.getExams().isEmpty());

        schedule.addExam(e1);
        schedule.addExam(e2);
        schedule.clearExams();
        assertTrue(schedule.getExams().isEmpty());
    }
}
