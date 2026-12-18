package edu.ieu.examscheduler.scheduler;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
    private List<String> lastValidationMessages = new ArrayList<>();
    private List<String> report = new ArrayList<>();
    private int deepestIndex;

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
        this.lastValidationMessages = new ArrayList<>();
        this.report = new ArrayList<>();
        this.deepestIndex = 0;

        report = checkFeasibility(period, courses, rooms);
        if (!report.isEmpty()) {
            return null;
        }

        // fail-first
        this.examsToPlace = new ArrayList<>();
        for (Course c : courses) {
            examsToPlace.add(new Exam(c));
        }
        examsToPlace.sort(Comparator.comparingInt((Exam e) -> e.getCourse().getStudentCount()).reversed());

        this.deadline = System.currentTimeMillis() + timeLimitMs;
        if (!backtrack(0, currentSchedule)) {
            reportSearchFailure();
            return null;
        }
        seatAllStudents(currentSchedule);
        // final check
        lastValidationMessages = validator.validateSchedule(currentSchedule);
        if (!lastValidationMessages.isEmpty()) {
            report.add("The generated schedule did not pass the final check:");
            report.addAll(lastValidationMessages);
            return null;
        }
        return currentSchedule;
    }

    public List<String> getReport() {
        return Collections.unmodifiableList(report);
    }

    public List<String> getLastValidationMessages() {
        return lastValidationMessages;
    }

    public boolean isTimeLimitReached() {
        return timeLimitReached;
    }

    private boolean backtrack(int index, Schedule s) {
        if (index == examsToPlace.size()) {
            return true;
        }
        deepestIndex = Math.max(deepestIndex, index);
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
        Set<Classroom> used = new HashSet<>();
        for (Exam e : currentSchedule.getExamsByTimeSlot(t)) {
            used.addAll(e.getClassrooms());
        }
        Map<Classroom, Integer> usageCount = new HashMap<>();
        for (Exam e : currentSchedule.getExams()) {
            for (Classroom room : e.getClassrooms()) {
                usageCount.merge(room, 1, Integer::sum);
            }
        }
        List<Classroom> free = new ArrayList<>();
        for (Classroom room : classrooms) {
            if (!used.contains(room)) {
                free.add(room);
            }
        }

        // Prefer a single free room that fits, picking the least-used room first.
        List<Classroom> singleRoomCandidates = new ArrayList<>();
        for (Classroom room : free) {
            if (room.getCapacity() >= c.getStudentCount()) {
                singleRoomCandidates.add(room);
            }
        }
        if (!singleRoomCandidates.isEmpty()) {
            singleRoomCandidates.sort(Comparator
                    .comparingInt((Classroom r) -> usageCount.getOrDefault(r, 0))
                    .thenComparing(Comparator.comparingInt(Classroom::getCapacity).reversed())
                    .thenComparing(Classroom::getName));
            List<Classroom> chosen = new ArrayList<>();
            chosen.add(singleRoomCandidates.get(0));
            return chosen;
        }

        // Otherwise combine free rooms (largest first, least-used on ties) to minimize splitting.
        free.sort(Comparator.comparingInt(Classroom::getCapacity).reversed()
                .thenComparingInt((Classroom r) -> usageCount.getOrDefault(r, 0))
                .thenComparing(Classroom::getName));

        List<Classroom> chosen = new ArrayList<>();
        int seats = 0;
        for (Classroom room : free) {
            chosen.add(room);
            seats += room.getCapacity();
            if (seats >= c.getStudentCount()) {
                return chosen;
            }
        }
        return null;
    }

    private void seatAllStudents(Schedule s) {
        for (Exam e : s.getExams()) {
            seatStudents(e);
        }
    }

    public void seatStudents(Exam e) {
        List<Student> students = new ArrayList<>(e.getCourse().getRegisteredStudents());
        students.sort(Comparator.comparing(Student::getStudentId));

        Map<Student, Classroom> seating = new HashMap<>();
        int next = 0;
        for (Classroom room : e.getClassrooms()) {
            for (int seat = 0; seat < room.getCapacity() && next < students.size(); seat++) {
                seating.put(students.get(next), room);
                next++;
            }
        }
        e.setSeating(seating);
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

    private void reportSearchFailure() {
        if (timeLimitReached) {
            report.add("No valid schedule was found within the time limit of "
                    + (timeLimitMs / 1000) + " seconds.");
        } else {
            report.add("No valid schedule was found for the current exam period.");
        }
        Exam stuck = examsToPlace.get(deepestIndex);
        report.add("The exam of " + stuck.getCourse().getCourseCode() + " ("
                + stuck.getCourse().getStudentCount() + " students) could not be placed.");
        report.add("Suggestion: add more days or more time slots per day and try again.");
    }

    private List<String> checkFeasibility(ExamPeriod p, List<Course> courses, List<Classroom> rooms) {
        List<String> msgs = new ArrayList<>();
        int days = p.getNumberOfDays();
        int slots = p.getSlotsPerDay();

        int totalSeats = 0;
        for (Classroom r : rooms) {
            totalSeats += r.getCapacity();
        }
        boolean seatProblem = false;
        for (Course c : courses) {
            if (c.getStudentCount() > totalSeats) {
                msgs.add(c.getCourseCode() + " has " + c.getStudentCount()
                        + " students, but all classrooms together have only " + totalSeats + " seats.");
                seatProblem = true;
            }
        }
        if (seatProblem) {
            msgs.add("Suggestion: add more classrooms or classrooms with a larger capacity.");
            return msgs;
        }

        int sessions = days * slots * rooms.size();
        if (courses.size() > sessions) {
            msgs.add("There are " + courses.size() + " exams, but the exam period has only "
                    + sessions + " places (" + plural(days, "day") + " x " + plural(slots, "slot") + " x "
                    + plural(rooms.size(), "classroom") + ").");
        }

        Map<Student, Integer> examCount = new HashMap<>();
        for (Course c : courses) {
            for (Student st : c.getRegisteredStudents()) {
                examCount.merge(st, 1, Integer::sum);
            }
        }
        Student busiest = null;
        int maxExams = 0;
        for (Map.Entry<Student, Integer> e : examCount.entrySet()) {
            if (e.getValue() > maxExams) {
                maxExams = e.getValue();
                busiest = e.getKey();
            }
        }
        int perDayStudent = Math.min(ConstraintValidator.MAX_EXAMS_PER_DAY, (slots + 1) / 2);
        if (busiest != null && maxExams > days * perDayStudent) {
            msgs.add(busiest.getStudentId() + " has " + maxExams + " exams, but at most "
                    + perDayStudent + " of them can be on the same day, so at least "
                    + plural(ceil(maxExams, perDayStudent), "day") + " are needed.");
        }

        List<Course> group = largestConflictGroup(courses);
        int perDayGroup = (slots + 1) / 2;
        if (group.size() > days * perDayGroup) {
            msgs.add(group.size() + " courses share students with each other, so their exams need "
                    + "different, non-consecutive time slots. With " + plural(slots, "slot") + " per day at most "
                    + perDayGroup + " of them fit in a day, so at least "
                    + plural(ceil(group.size(), perDayGroup), "day") + " are needed.");
        }

        if (!msgs.isEmpty()) {
            msgs.add(suggestion(days, slots, rooms.size(), courses.size(), maxExams, group.size()));
        }
        return msgs;
    }

    private String suggestion(int days, int slots, int roomCount, int examCount, int maxExams, int groupSize) {
        int neededDays = days;
        while (!fits(neededDays, slots, roomCount, examCount, maxExams, groupSize)) {
            neededDays++;
        }
        String text = "Suggestion: use at least " + plural(neededDays, "day") + " with "
                + plural(slots, "slot") + " per day";
        for (int s = slots + 1; s <= 10; s++) {
            if (fits(days, s, roomCount, examCount, maxExams, groupSize)) {
                text += ", or keep " + plural(days, "day") + " and use at least " + plural(s, "slot") + " per day";
                break;
            }
        }
        return text + ". Fewer can never work, but a schedule is still not guaranteed.";
    }

    private boolean fits(int days, int slots, int roomCount, int examCount, int maxExams, int groupSize) {
        int perDayStudent = Math.min(ConstraintValidator.MAX_EXAMS_PER_DAY, (slots + 1) / 2);
        int perDayGroup = (slots + 1) / 2;
        return examCount <= days * slots * roomCount
                && maxExams <= days * perDayStudent
                && groupSize <= days * perDayGroup;
    }

    // greedy: largest set of courses where every two courses share a student
    private List<Course> largestConflictGroup(List<Course> courses) {
        List<Set<Student>> students = new ArrayList<>();
        for (Course c : courses) {
            students.add(new HashSet<>(c.getRegisteredStudents()));
        }
        List<Course> best = new ArrayList<>();
        for (int start = 0; start < courses.size(); start++) {
            List<Integer> group = new ArrayList<>();
            group.add(start);
            for (int i = 0; i < courses.size(); i++) {
                if (i == start) {
                    continue;
                }
                boolean sharesWithAll = true;
                for (int j : group) {
                    if (Collections.disjoint(students.get(i), students.get(j))) {
                        sharesWithAll = false;
                        break;
                    }
                }
                if (sharesWithAll) {
                    group.add(i);
                }
            }
            if (group.size() > best.size()) {
                best = new ArrayList<>();
                for (int i : group) {
                    best.add(courses.get(i));
                }
            }
        }
        return best;
    }

    private String plural(int n, String word) {
        return n + " " + word + (n == 1 ? "" : "s");
    }

    private int ceil(int a, int b) {
        return (a + b - 1) / b;
    }
}