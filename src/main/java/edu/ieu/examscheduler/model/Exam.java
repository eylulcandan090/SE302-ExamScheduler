package edu.ieu.examscheduler.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Represents an exam for a single {@link Course}, assigned to one {@link TimeSlot}
 * and one or more {@link Classroom} instances, along with per-student seating assignments.
 */
public class Exam {

    private final Course course;
    private TimeSlot timeSlot;
    private List<Classroom> classrooms;
    private Map<Student, Classroom> seating;

    /**
     * Creates an unscheduled exam for the given course.
     *
     * @param course the course this exam belongs to; must not be {@code null}
     * @throws IllegalArgumentException if {@code course} is {@code null}
     */
    public Exam(Course course) {
        if (course == null) {
            throw new IllegalArgumentException("Course must not be null.");
        }
        this.course = course;
        this.timeSlot = null;
        this.classrooms = new ArrayList<>();
        this.seating = new HashMap<>();
    }

    /**
     * Creates an exam for the given course and immediately assigns it to the specified
     * time slot and classrooms.
     *
     * @param course     the course this exam belongs to; must not be {@code null}
     * @param timeSlot   the time slot assigned to this exam, or {@code null} if unscheduled
     * @param classrooms the classrooms assigned to this exam, or {@code null} for none
     * @throws IllegalArgumentException if {@code course} is {@code null}
     */
    public Exam(Course course, TimeSlot timeSlot, List<Classroom> classrooms) {
        this(course);
        assign(timeSlot, classrooms);
    }

    /**
     * Returns the course associated with this exam.
     *
     * @return the course
     */
    public Course getCourse() {
        return course;
    }

    /**
     * Returns the time slot assigned to this exam, or {@code null} if not yet assigned.
     *
     * @return the assigned time slot, or {@code null}
     */
    public TimeSlot getTimeSlot() {
        return timeSlot;
    }

    /**
     * Returns an unmodifiable copy of the classrooms assigned to this exam.
     *
     * @return an unmodifiable list of assigned classrooms
     */
    public List<Classroom> getClassrooms() {
        return Collections.unmodifiableList(new ArrayList<>(classrooms));
    }

    /**
     * Returns the specific classroom assigned to the given student in this exam,
     * or {@code null} if {@code s} is {@code null} or has no assigned seat.
     *
     * @param s the student to look up
     * @return the student's assigned classroom, or {@code null}
     */
    public Classroom getClassroomOf(Student s) {
        if (s == null) {
            return null;
        }
        return seating.get(s);
    }

    /**
     * Returns the combined seating capacity of all classrooms assigned to this exam.
     *
     * @return total capacity across assigned classrooms, or {@code 0} if no classrooms are assigned
     */
    public int getTotalCapacity() {
        int total = 0;
        for (Classroom classroom : classrooms) {
            total += classroom.getCapacity();
        }
        return total;
    }

    /**
     * Assigns this exam to the specified time slot and classrooms, deduplicating rooms
     * and ignoring any {@code null} room entries. Existing seating assignments are cleared
     * because the room assignment changed.
     *
     * @param t     the time slot to assign, or {@code null}
     * @param rooms the list of classrooms to assign, or {@code null} for an empty list
     */
    public void assign(TimeSlot t, List<Classroom> rooms) {
        List<Classroom> updatedClassrooms = new ArrayList<>();
        if (rooms != null) {
            for (Classroom room : rooms) {
                if (room != null && !updatedClassrooms.contains(room)) {
                    updatedClassrooms.add(room);
                }
            }
        }
        this.timeSlot = t;
        this.classrooms = updatedClassrooms;
        this.seating.clear();
    }

    /**
     * Returns whether this exam has both a time slot and at least one classroom assigned.
     *
     * @return {@code true} if scheduled, {@code false} otherwise
     */
    public boolean isScheduled() {
        return timeSlot != null && !classrooms.isEmpty();
    }

    /**
     * Clears the assigned time slot, classrooms, and student seating for this exam.
     */
    public void clearAssignment() {
        this.timeSlot = null;
        this.classrooms.clear();
        this.seating.clear();
    }

    /**
     * Returns an unmodifiable view of the student-to-classroom seating map.
     *
     * @return an unmodifiable view of the seating assignments
     */
    public Map<Student, Classroom> getSeating() {
        return Collections.unmodifiableMap(seating);
    }

    /**
     * Replaces the seating map with a defensive copy of the given map, ignoring any entries
     * with {@code null} keys or values. If {@code seating} is {@code null}, resets seating to an empty map.
     *
     * @param seating the new student-to-classroom seating map, or {@code null}
     */
    public void setSeating(Map<Student, Classroom> seating) {
        Map<Student, Classroom> copy = new HashMap<>();
        if (seating != null) {
            for (Map.Entry<Student, Classroom> entry : seating.entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    copy.put(entry.getKey(), entry.getValue());
                }
            }
        }
        this.seating = copy;
    }

    /**
     * Assigns a single student to a specific classroom for this exam.
     *
     * @param student   the student to seat; must not be {@code null}
     * @param classroom the classroom assigned to the student; must not be {@code null}
     * @throws IllegalArgumentException if {@code student} or {@code classroom} is {@code null}
     */
    public void assignSeat(Student student, Classroom classroom) {
        if (student == null) {
            throw new IllegalArgumentException("Student must not be null.");
        }
        if (classroom == null) {
            throw new IllegalArgumentException("Classroom must not be null.");
        }
        this.seating.put(student, classroom);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Exam)) {
            return false;
        }
        Exam other = (Exam) o;
        return Objects.equals(course, other.course);
    }

    @Override
    public int hashCode() {
        return Objects.hash(course);
    }

    @Override
    public String toString() {
        return "Exam{course=" + course
                + ", timeSlot=" + (timeSlot != null ? timeSlot : "unscheduled")
                + ", classrooms=" + classrooms + "}";
    }
}
