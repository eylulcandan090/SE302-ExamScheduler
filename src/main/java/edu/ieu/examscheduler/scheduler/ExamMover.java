package edu.ieu.examscheduler.scheduler;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Moves a single exam to another time slot and/or classrooms by hand (FR8).
 * The same mandatory constraints that are used while generating the schedule are checked;
 * if any of them would be violated, the exam is left exactly as it was and the reasons are returned.
 */
public class ExamMover {

    /** The outcome of a move request. */
    public static final class MoveResult {
        private final boolean moved;
        private final List<String> reasons;

        MoveResult(boolean moved, List<String> reasons) {
            this.moved = moved;
            this.reasons = List.copyOf(reasons);
        }

        /** Returns {@code true} if the exam was moved. */
        public boolean isMoved() {
            return moved;
        }

        /** Returns the reasons why the move was rejected (empty if it was applied). */
        public List<String> getReasons() {
            return reasons;
        }

        /** Returns the reasons as one text, one reason per line. */
        public String getMessage() {
            return String.join("\n", reasons);
        }
    }

    private final ConstraintValidator validator;
    private final ScheduleGenerator seater;

    public ExamMover() {
        this(new ConstraintValidator(), new ScheduleGenerator());
    }

    public ExamMover(ConstraintValidator validator, ScheduleGenerator seater) {
        this.validator = validator;
        this.seater = seater;
    }

    /**
     * Tries to move {@code exam} to {@code newSlot} and {@code newRooms}.
     *
     * @param schedule the schedule that contains the exam
     * @param exam     the exam to move
     * @param newSlot  the new time slot
     * @param newRooms the new classroom(s)
     * @return the result; if it is not moved, the exam is unchanged
     */
    public MoveResult move(Schedule schedule, Exam exam, TimeSlot newSlot, List<Classroom> newRooms) {
        List<String> reasons = new ArrayList<>();
        if (schedule == null || exam == null || schedule.getExamByCourse(exam.getCourse()) != exam) {
            reasons.add("The exam is not part of the current schedule.");
            return new MoveResult(false, reasons);
        }
        String code = exam.getCourse().getCourseCode();
        if (newSlot == null || !schedule.getExamPeriod().generateTimeSlots().contains(newSlot)) {
            reasons.add("The selected time slot is not inside the exam period.");
        }
        if (newRooms == null || newRooms.isEmpty()) {
            reasons.add("At least one classroom must be selected.");
        }
        if (!reasons.isEmpty()) {
            return new MoveResult(false, reasons);
        }

        // Remember the old state so that it can be restored.
        TimeSlot oldSlot = exam.getTimeSlot();
        List<Classroom> oldRooms = new ArrayList<>(exam.getClassrooms());
        Map<Student, Classroom> oldSeating = Map.copyOf(exam.getSeating());

        exam.assign(newSlot, newRooms);

        if (!validator.hasSufficientCapacity(exam)) {
            reasons.add(code + " has " + exam.getCourse().getStudentCount()
                    + " students, but the selected classrooms have only " + exam.getTotalCapacity() + " seats.");
        }
        if (validator.hasClassroomConflict(exam, schedule)) {
            reasons.add("A selected classroom is already used by another exam in this time slot"
                    + describe(classroomConflictWith(exam, schedule)) + ".");
        }
        if (validator.hasStudentConflict(exam, schedule)) {
            reasons.add("Some students of " + code + " have another exam in the same time slot"
                    + describe(studentConflictWith(exam, schedule, false)) + ".");
        }
        if (validator.hasConsecutiveExam(exam, schedule)) {
            reasons.add("Some students of " + code + " would have exams in two consecutive time slots"
                    + describe(consecutiveWith(exam, schedule)) + ".");
        }
        if (validator.exceedsDailyLimit(exam, schedule)) {
            reasons.add("Some students of " + code + " would have more than "
                    + ConstraintValidator.MAX_EXAMS_PER_DAY + " exams on that day.");
        }

        if (!reasons.isEmpty()) {
            exam.assign(oldSlot, oldRooms);   // roll back
            exam.setSeating(oldSeating);
            return new MoveResult(false, reasons);
        }
        seater.seatStudents(exam);
        return new MoveResult(true, reasons);
    }

    private String describe(Exam other) {
        return other == null ? "" : " (" + other.getCourse().getCourseCode() + ")";
    }

    private Exam classroomConflictWith(Exam e, Schedule s) {
        for (Exam other : s.getExamsByTimeSlot(e.getTimeSlot())) {
            if (other != e && !other.getCourse().equals(e.getCourse())) {
                for (Classroom r : e.getClassrooms()) {
                    if (other.getClassrooms().contains(r)) {
                        return other;
                    }
                }
            }
        }
        return null;
    }

    private Exam studentConflictWith(Exam e, Schedule s, boolean consecutive) {
        Set<Student> mine = new HashSet<>(e.getCourse().getRegisteredStudents());
        for (Exam other : s.getExams()) {
            TimeSlot t = other.getTimeSlot();
            if (other.getCourse().equals(e.getCourse()) || t == null) {
                continue;
            }
            boolean timeMatch = consecutive ? e.getTimeSlot().isConsecutive(t) : e.getTimeSlot().equals(t);
            if (!timeMatch) {
                continue;
            }
            for (Student st : other.getCourse().getRegisteredStudents()) {
                if (mine.contains(st)) {
                    return other;
                }
            }
        }
        return null;
    }

    private Exam consecutiveWith(Exam e, Schedule s) {
        return studentConflictWith(e, s, true);
    }
}
