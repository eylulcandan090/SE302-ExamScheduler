package edu.ieu.examscheduler.model;

import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExamTest {

    @Test
    void constructorRejectsNullCourse() {
        assertThrows(IllegalArgumentException.class, () -> new Exam(null));
        TimeSlot slot = new TimeSlot(1, 1, LocalTime.of(9, 0));
        assertThrows(IllegalArgumentException.class, () -> new Exam(null, slot, List.of()));
    }

    @Test
    void singleArgConstructorInitializesUnscheduledExam() {
        Course course = new Course("SE302");
        Exam exam = new Exam(course);

        assertEquals(course, exam.getCourse());
        assertNull(exam.getTimeSlot());
        assertTrue(exam.getClassrooms().isEmpty());
        assertTrue(exam.getSeating().isEmpty());
        assertEquals(0, exam.getTotalCapacity());
        assertFalse(exam.isScheduled());
    }

    @Test
    void multiClassroomCapacityAndDeduplicationAndNullFiltering() {
        Course course = new Course("SE302");
        TimeSlot slot = new TimeSlot(1, 1, LocalTime.of(9, 0));
        Classroom roomA = new Classroom("M101", 40);
        Classroom roomADup = new Classroom("M101", 40);
        Classroom roomB = new Classroom("M102", 60);

        Exam exam = new Exam(course, slot, Arrays.asList(roomA, null, roomB, roomADup, null));

        assertTrue(exam.isScheduled());
        assertEquals(slot, exam.getTimeSlot());
        assertEquals(List.of(roomA, roomB), exam.getClassrooms());
        assertEquals(100, exam.getTotalCapacity());
    }

    @Test
    void getClassroomsReturnsUnmodifiableDefensiveCopy() {
        Course course = new Course("SE302");
        TimeSlot slot = new TimeSlot(1, 1, LocalTime.of(9, 0));
        Classroom room = new Classroom("M101", 40);
        List<Classroom> source = new ArrayList<>();
        source.add(room);

        Exam exam = new Exam(course, slot, source);
        source.add(new Classroom("M102", 50));

        List<Classroom> rooms = exam.getClassrooms();
        assertEquals(1, rooms.size());
        assertThrows(UnsupportedOperationException.class, () -> rooms.add(new Classroom("M103", 30)));
    }

    @Test
    void seatingAssignmentAndGetClassroomOf() {
        Course course = new Course("SE302");
        TimeSlot slot = new TimeSlot(1, 2, LocalTime.of(11, 0));
        Classroom roomA = new Classroom("M101", 30);
        Classroom roomB = new Classroom("M102", 30);
        Student s1 = new Student("S001");
        Student s2 = new Student("S002");
        Student s3 = new Student("S003");

        Exam exam = new Exam(course, slot, List.of(roomA, roomB));
        exam.assignSeat(s1, roomA);
        exam.assignSeat(s2, roomB);

        assertEquals(roomA, exam.getClassroomOf(s1));
        assertEquals(roomA, exam.getClassroomOf(new Student("S001")));
        assertEquals(roomB, exam.getClassroomOf(s2));
        assertNull(exam.getClassroomOf(s3));
        assertNull(exam.getClassroomOf(null));
        assertThrows(UnsupportedOperationException.class, () -> exam.getSeating().put(s3, roomA));
    }

    @Test
    void assignSeatRejectsNullArguments() {
        Exam exam = new Exam(new Course("SE302"));
        Student s = new Student("S001");
        Classroom room = new Classroom("M101", 30);

        assertThrows(IllegalArgumentException.class, () -> exam.assignSeat(null, room));
        assertThrows(IllegalArgumentException.class, () -> exam.assignSeat(s, null));
    }

    @Test
    void setSeatingMakesDefensiveCopyAndHandlesNull() {
        Exam exam = new Exam(new Course("SE302"));
        Student s1 = new Student("S001");
        Student s2 = new Student("S002");
        Classroom roomA = new Classroom("M101", 30);

        Map<Student, Classroom> map = new HashMap<>();
        map.put(s1, roomA);
        map.put(null, roomA);
        map.put(s2, null);

        exam.setSeating(map);
        map.clear();

        assertEquals(1, exam.getSeating().size());
        assertEquals(roomA, exam.getClassroomOf(s1));

        exam.setSeating(null);
        assertTrue(exam.getSeating().isEmpty());
    }

    @Test
    void assignClearsPreviousSeatingAndHandlesNullRooms() {
        Course course = new Course("SE302");
        TimeSlot slot1 = new TimeSlot(1, 1, LocalTime.of(9, 0));
        TimeSlot slot2 = new TimeSlot(2, 1, LocalTime.of(9, 0));
        Classroom roomA = new Classroom("M101", 40);
        Classroom roomB = new Classroom("M102", 50);
        Student s1 = new Student("S001");

        Exam exam = new Exam(course, slot1, List.of(roomA));
        exam.assignSeat(s1, roomA);
        assertEquals(roomA, exam.getClassroomOf(s1));

        exam.assign(slot2, List.of(roomB));
        assertEquals(slot2, exam.getTimeSlot());
        assertEquals(List.of(roomB), exam.getClassrooms());
        assertTrue(exam.getSeating().isEmpty());
        assertNull(exam.getClassroomOf(s1));

        exam.assign(slot2, null);
        assertTrue(exam.getClassrooms().isEmpty());
        assertFalse(exam.isScheduled());
    }

    @Test
    void clearAssignmentResetsTimeSlotClassroomsAndSeating() {
        Course course = new Course("SE302");
        TimeSlot slot = new TimeSlot(1, 1, LocalTime.of(9, 0));
        Classroom room = new Classroom("M101", 40);
        Student s1 = new Student("S001");

        Exam exam = new Exam(course, slot, List.of(room));
        exam.assignSeat(s1, room);

        exam.clearAssignment();

        assertNull(exam.getTimeSlot());
        assertTrue(exam.getClassrooms().isEmpty());
        assertTrue(exam.getSeating().isEmpty());
        assertEquals(0, exam.getTotalCapacity());
        assertFalse(exam.isScheduled());
    }

    @Test
    void equalsAndHashCodeAreBasedOnCourse() {
        Exam e1 = new Exam(new Course("SE302"), new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(new Classroom("M101", 40)));
        Exam e2 = new Exam(new Course("SE302"), new TimeSlot(2, 2, LocalTime.of(11, 0)), List.of(new Classroom("M102", 50)));
        Exam e3 = new Exam(new Course("SE301"));

        assertEquals(e1, e2);
        assertEquals(e1.hashCode(), e2.hashCode());
        assertNotEquals(e1, e3);
        assertNotEquals(e1, null);
        assertNotEquals(e1, "SE302");
    }
}
