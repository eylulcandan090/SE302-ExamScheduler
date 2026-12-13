package edu.ieu.examscheduler.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Represents an exam schedule for a given {@link ExamPeriod}, holding at most one {@link Exam}
 * per {@link Course} and providing query methods for UI views, validation, and exporting.
 */
public class Schedule {

    private static final Comparator<Exam> EXAM_TIME_COMPARATOR = Comparator.comparing(
            Exam::getTimeSlot,
            Comparator.nullsLast(
                    Comparator.comparingInt(TimeSlot::getDay)
                            .thenComparingInt(TimeSlot::getSlotNumber)));

    private final ExamPeriod examPeriod;
    private final List<Exam> exams;
    private boolean outdated;

    /**
     * Creates an empty schedule for the given exam period.
     *
     * @param examPeriod the exam period defining available days and time slots; must not be {@code null}
     * @throws IllegalArgumentException if {@code examPeriod} is {@code null}
     */
    public Schedule(ExamPeriod examPeriod) {
        if (examPeriod == null) {
            throw new IllegalArgumentException("ExamPeriod must not be null.");
        }
        this.examPeriod = examPeriod;
        this.exams = new ArrayList<>();
        this.outdated = false;
    }

    /**
     * Returns the exam period associated with this schedule.
     *
     * @return the exam period
     */
    public ExamPeriod getExamPeriod() {
        return examPeriod;
    }

    /**
     * Returns an unmodifiable list of all exams currently in this schedule.
     *
     * @return an unmodifiable list of exams
     */
    public List<Exam> getExams() {
        return Collections.unmodifiableList(new ArrayList<>(exams));
    }

    /**
     * Adds an exam to this schedule. If an exam for the same course already exists,
     * it is replaced so that each course has at most one exam.
     *
     * @param e the exam to add; must not be {@code null}
     * @throws IllegalArgumentException if {@code e} is {@code null}
     */
    public void addExam(Exam e) {
        if (e == null) {
            throw new IllegalArgumentException("Exam must not be null.");
        }
        for (int i = 0; i < exams.size(); i++) {
            if (exams.get(i).getCourse().equals(e.getCourse())) {
                exams.set(i, e);
                return;
            }
        }
        exams.add(e);
    }

    /**
     * Returns the exam scheduled for the given course, or {@code null} if none exists
     * or {@code c} is {@code null}.
     *
     * @param c the course to search for
     * @return the matching exam, or {@code null}
     */
    public Exam getExamByCourse(Course c) {
        if (c == null) {
            return null;
        }
        for (Exam exam : exams) {
            if (exam.getCourse().equals(c)) {
                return exam;
            }
        }
        return null;
    }

    /**
     * Returns all exams assigned to the given classroom, sorted by day and slot number
     * when a time slot is present (unscheduled exams appear last).
     *
     * @param r the classroom to filter by
     * @return a list of matching exams, or an empty list if {@code r} is {@code null} or none match
     */
    public List<Exam> getExamsByClassroom(Classroom r) {
        List<Exam> result = new ArrayList<>();
        if (r == null) {
            return result;
        }
        for (Exam exam : exams) {
            if (exam.getClassrooms().contains(r)) {
                result.add(exam);
            }
        }
        result.sort(EXAM_TIME_COMPARATOR);
        return result;
    }

    /**
     * Returns all exams for courses in which the given student is registered,
     * sorted by day and slot number when a time slot is present (unscheduled exams appear last).
     *
     * @param s the student to filter by
     * @return a list of matching exams, or an empty list if {@code s} is {@code null} or none match
     */
    public List<Exam> getExamsByStudent(Student s) {
        List<Exam> result = new ArrayList<>();
        if (s == null) {
            return result;
        }
        for (Exam exam : exams) {
            if (exam.getCourse().getRegisteredStudents().contains(s)) {
                result.add(exam);
            }
        }
        result.sort(EXAM_TIME_COMPARATOR);
        return result;
    }

    /**
     * Returns all exams scheduled on the given day, sorted by slot number in ascending order.
     *
     * @param day the 1-based exam day number
     * @return a list of exams scheduled on {@code day}, sorted by slot number ascending
     */
    public List<Exam> getExamsByDay(int day) {
        List<Exam> result = new ArrayList<>();
        for (Exam exam : exams) {
            if (exam.getTimeSlot() != null && exam.getTimeSlot().getDay() == day) {
                result.add(exam);
            }
        }
        result.sort(Comparator.comparingInt(e -> e.getTimeSlot().getSlotNumber()));
        return result;
    }

    /**
     * Returns whether this schedule is marked as outdated due to changes in underlying data
     * or exam period configuration.
     *
     * @return {@code true} if the schedule is outdated, {@code false} otherwise
     */
    public boolean isOutdated() {
        return outdated;
    }

    /**
     * Sets whether this schedule is outdated.
     *
     * @param flag {@code true} to mark the schedule as outdated, {@code false} otherwise
     */
    public void setOutdated(boolean flag) {
        this.outdated = flag;
    }

    /**
     * Removes the given exam from this schedule.
     *
     * @param e the exam to remove
     * @return {@code true} if the exam was present and removed, {@code false} otherwise
     */
    public boolean removeExam(Exam e) {
        if (e == null) {
            return false;
        }
        return exams.remove(e);
    }

    /**
     * Removes the exam associated with the given course from this schedule.
     *
     * @param c the course whose exam should be removed
     * @return {@code true} if an exam for the course was present and removed, {@code false} otherwise
     */
    public boolean removeExamByCourse(Course c) {
        if (c == null) {
            return false;
        }
        return exams.removeIf(exam -> exam.getCourse().equals(c));
    }

    /**
     * Returns all exams scheduled in the specified time slot.
     *
     * @param t the time slot to filter by
     * @return a list of exams scheduled in {@code t}, or an empty list if {@code t} is {@code null} or none match
     */
    public List<Exam> getExamsByTimeSlot(TimeSlot t) {
        List<Exam> result = new ArrayList<>();
        if (t == null) {
            return result;
        }
        for (Exam exam : exams) {
            if (t.equals(exam.getTimeSlot())) {
                result.add(exam);
            }
        }
        return result;
    }

    /**
     * Removes all exams from this schedule.
     */
    public void clearExams() {
        exams.clear();
    }

    @Override
    public String toString() {
        return "Schedule{days=" + examPeriod.getNumberOfDays()
                + ", slotsPerDay=" + examPeriod.getSlotsPerDay()
                + ", exams=" + exams.size()
                + ", outdated=" + outdated + "}";
    }
}
