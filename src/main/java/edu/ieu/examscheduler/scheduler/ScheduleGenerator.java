package edu.ieu.examscheduler.scheduler;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.TimeSlot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ScheduleGenerator {

    public static final long DEFAULT_TIME_LIMIT_MS = 10_000;

    private final ConstraintValidator validator;
    private final long timeLimitMs;

    private List<Exam> examsToPlace;
    private List<TimeSlot> timeSlots;
    private List<Classroom> classrooms;
    private Schedule currentSchedule;
    private long deadline;
    private boolean timeLimitReached;

    public ScheduleGenerator() {
        this(new ConstraintValidator(), DEFAULT_TIME_LIMIT_MS);
    }

    public ScheduleGenerator(ConstraintValidator validator, long timeLimitMs) {
        this.validator = validator;
        this.timeLimitMs = timeLimitMs;
    }

    public Schedule generateSchedule(ExamPeriod period) {
        DataManager dm = DataManager.getInstance();
        return generateSchedule(period, dm.getCourses(), dm.getClassrooms());
    }

    public Schedule generateSchedule(ExamPeriod period, List<Course> courses, List<Classroom> rooms) {
        if (period == null) {
            throw new IllegalArgumentException("ExamPeriod must not be null.");
        }
        this.timeSlots = period.generateTimeSlots();
        this.classrooms = new ArrayList<>(rooms);
        this.currentSchedule = new Schedule(period);
        this.timeLimitReached = false;

        // fail-first
        this.examsToPlace = new ArrayList<>();
        for (Course c : courses) {
            examsToPlace.add(new Exam(c));
        }
        examsToPlace.sort(Comparator.comparingInt((Exam e) -> e.getCourse().getStudentCount()).reversed());

        this.deadline = System.currentTimeMillis() + timeLimitMs;
        if (backtrack(0, currentSchedule)) {
            return currentSchedule;
        }
        return null;
    }

    public boolean isTimeLimitReached() {
        return timeLimitReached;
    }

    private boolean backtrack(int index, Schedule s) {
        if (index == examsToPlace.size()) {
            return true;
        }
        if (System.currentTimeMillis() > deadline) {
            timeLimitReached = true;
            return false;
        }
        Exam exam = examsToPlace.get(index);
        for (TimeSlot t : slotsLeastBusyDayFirst(s)) {
            List<Classroom> rooms = selectClassrooms(exam.getCourse(), t);
            if (rooms == null) {
                continue;
            }
            exam.assign(t, rooms);
            if (validator.isValidAssignment(exam, s)) {
                s.addExam(exam);
                if (backtrack(index + 1, s)) {
                    return true;
                }
                s.removeExam(exam); // backtrack
            }
            if (timeLimitReached) {
                break;
            }
        }
        exam.clearAssignment();
        return false;
    }

    private List<Classroom> selectClassrooms(Course c, TimeSlot t) {
        List<Classroom> used = new ArrayList<>();
        for (Exam e : currentSchedule.getExamsByTimeSlot(t)) {
            used.addAll(e.getClassrooms());
        }
        List<Classroom> chosen = new ArrayList<>();
        int seats = 0;
        for (Classroom room : classrooms) {
            if (used.contains(room)) {
                continue;
            }
            chosen.add(room);
            seats += room.getCapacity();
            if (seats >= c.getStudentCount()) {
                return chosen;
            }
        }
        return null;
    }

    private List<TimeSlot> slotsLeastBusyDayFirst(Schedule s) {
        Map<Integer, Integer> examsPerDay = new HashMap<>();
        for (Exam e : s.getExams()) {
            examsPerDay.merge(e.getTimeSlot().getDay(), 1, Integer::sum);
        }
        List<TimeSlot> ordered = new ArrayList<>(timeSlots);
        ordered.sort(Comparator
                .comparingInt((TimeSlot t) -> examsPerDay.getOrDefault(t.getDay(), 0))
                .thenComparingInt(TimeSlot::getDay)
                .thenComparingInt(TimeSlot::getSlotNumber));
        return ordered;
    }
}