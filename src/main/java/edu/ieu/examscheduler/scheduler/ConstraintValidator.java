package edu.ieu.examscheduler.scheduler;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;


public class ConstraintValidator {


    public static final int MAX_EXAMS_PER_DAY = 2;


    public boolean isValidAssignment(Exam e, Schedule s) {
        if (e == null || e.getTimeSlot() == null) {
            return false;
        }
        return hasSufficientCapacity(e)
                && !hasClassroomConflict(e, s)
                && !hasStudentConflict(e, s)
                && !hasConsecutiveExam(e, s)
                && !exceedsDailyLimit(e, s);
    }


    public boolean hasStudentConflict(Exam e, Schedule s) {
        Set<Student> students = studentsOf(e);
        for (Exam other : otherExams(e, s)) {
            if (e.getTimeSlot().equals(other.getTimeSlot()) && sharesStudent(students, other)) {
                return true;
            }
        }
        return false;
    }


    public boolean hasConsecutiveExam(Exam e, Schedule s) {
        Set<Student> students = studentsOf(e);
        for (Exam other : otherExams(e, s)) {
            TimeSlot t = other.getTimeSlot();
            if (t != null && e.getTimeSlot().isConsecutive(t) && sharesStudent(students, other)) {
                return true;
            }
        }
        return false;
    }


    public boolean exceedsDailyLimit(Exam e, Schedule s) {
        Set<Student> students = studentsOf(e);
        // How many other exams each student of e already has on the same day
        Map<Student, Integer> examsOnDay = new HashMap<>();
        for (Exam other : otherExams(e, s)) {
            TimeSlot t = other.getTimeSlot();
            if (t == null || !e.getTimeSlot().isSameDay(t)) {
                continue;
            }
            for (Student st : other.getCourse().getRegisteredStudents()) {
                if (students.contains(st)) {
                    int count = examsOnDay.getOrDefault(st, 0) + 1;
                    // other exams + exam e itself
                    if (count + 1 > MAX_EXAMS_PER_DAY) {
                        return true;
                    }
                    examsOnDay.put(st, count);
                }
            }
        }
        return false;
    }


    public boolean hasClassroomConflict(Exam e, Schedule s) {
        for (Exam other : otherExams(e, s)) {
            if (!e.getTimeSlot().equals(other.getTimeSlot())) {
                continue;
            }
            for (Classroom room : e.getClassrooms()) {
                if (other.getClassrooms().contains(room)) {
                    return true;
                }
            }
        }
        return false;
    }


    public boolean hasSufficientCapacity(Exam e) {
        return !e.getClassrooms().isEmpty()
                && e.getTotalCapacity() >= e.getCourse().getStudentCount();
    }

    //Checks a complete schedule

    public List<String> validateSchedule(Schedule s) {
        List<String> messages = new ArrayList<>();
        if (s == null) {
            messages.add("There is no schedule to check.");
            return messages;
        }
        List<Exam> exams = s.getExams();

        for (Exam e : exams) {
            String code = e.getCourse().getCourseCode();
            if (!e.isScheduled()) {
                messages.add(code + " has no time slot or classroom.");
                continue;
            }
            if (!hasSufficientCapacity(e)) {
                messages.add(code + " has " + e.getCourse().getStudentCount()
                        + " students but its classrooms have only " + e.getTotalCapacity() + " seats.");
            }
            checkSeating(e, messages);
        }

        // Pairwise rules
        for (int i = 0; i < exams.size(); i++) {
            Exam a = exams.get(i);
            if (!a.isScheduled()) {
                continue;
            }
            for (int j = i + 1; j < exams.size(); j++) {
                Exam b = exams.get(j);
                if (!b.isScheduled()) {
                    continue;
                }
                TimeSlot ta = a.getTimeSlot();
                TimeSlot tb = b.getTimeSlot();
                if (ta.equals(tb)) {
                    for (Classroom room : a.getClassrooms()) {
                        if (b.getClassrooms().contains(room)) {
                            messages.add(room.getName() + " has two exams on " + ta + ": "
                                    + a.getCourse().getCourseCode() + " and " + b.getCourse().getCourseCode() + ".");
                        }
                    }
                }
                if (ta.equals(tb) || ta.isConsecutive(tb)) {
                    for (Student st : sharedStudents(a, b)) {
                        if (ta.equals(tb)) {
                            messages.add(st.getStudentId() + " has two exams at the same time on " + ta + ": "
                                    + a.getCourse().getCourseCode() + " and " + b.getCourse().getCourseCode() + ".");
                        } else {
                            messages.add(st.getStudentId() + " has two consecutive exams on Day " + ta.getDay() + ": "
                                    + describe(a) + " and " + describe(b) + ".");
                        }
                    }
                }
            }
        }

        // Daily limit
        Map<Student, Map<Integer, List<Exam>>> perStudentDay = new HashMap<>();
        for (Exam e : exams) {
            if (!e.isScheduled()) {
                continue;
            }
            for (Student st : e.getCourse().getRegisteredStudents()) {
                perStudentDay.computeIfAbsent(st, k -> new HashMap<>())
                        .computeIfAbsent(e.getTimeSlot().getDay(), k -> new ArrayList<>())
                        .add(e);
            }
        }
        for (Map.Entry<Student, Map<Integer, List<Exam>>> entry : perStudentDay.entrySet()) {
            for (Map.Entry<Integer, List<Exam>> day : entry.getValue().entrySet()) {
                if (day.getValue().size() > MAX_EXAMS_PER_DAY) {
                    messages.add(entry.getKey().getStudentId() + " has " + day.getValue().size()
                            + " exams on Day " + day.getKey() + ", but the limit is " + MAX_EXAMS_PER_DAY + ".");
                }
            }
        }
        return messages;
    }

    //helpers

    //Seating check
    private void checkSeating(Exam e, List<String> messages) {
        String code = e.getCourse().getCourseCode();
        Map<Student, Classroom> seating = e.getSeating();
        int notSeated = 0;
        for (Student st : e.getCourse().getRegisteredStudents()) {
            Classroom room = seating.get(st);
            if (room == null) {
                notSeated++;
            } else if (!e.getClassrooms().contains(room)) {
                messages.add(st.getStudentId() + " is seated in " + room.getName()
                        + ", which is not a classroom of " + code + ".");
            }
        }
        if (notSeated > 0) {
            messages.add(code + ": " + notSeated + " registered student(s) have no seat in a classroom.");
        }
        Map<Classroom, Integer> perRoom = new HashMap<>();
        for (Classroom room : seating.values()) {
            perRoom.merge(room, 1, Integer::sum);
        }
        for (Map.Entry<Classroom, Integer> entry : perRoom.entrySet()) {
            if (entry.getValue() > entry.getKey().getCapacity()) {
                messages.add(code + ": " + entry.getValue() + " students are seated in " + entry.getKey().getName()
                        + ", but its capacity is " + entry.getKey().getCapacity() + ".");
            }
        }
    }

    private List<Exam> otherExams(Exam e, Schedule s) {
        List<Exam> result = new ArrayList<>();
        if (s == null) {
            return result;
        }
        for (Exam other : s.getExams()) {
            if (!other.getCourse().equals(e.getCourse()) && other.getTimeSlot() != null) {
                result.add(other);
            }
        }
        return result;
    }

    private Set<Student> studentsOf(Exam e) {
        return new HashSet<>(e.getCourse().getRegisteredStudents());
    }

    private boolean sharesStudent(Set<Student> students, Exam other) {
        for (Student st : other.getCourse().getRegisteredStudents()) {
            if (students.contains(st)) {
                return true;
            }
        }
        return false;
    }

    private List<Student> sharedStudents(Exam a, Exam b) {
        Set<Student> studentsOfA = studentsOf(a);
        List<Student> result = new ArrayList<>();
        for (Student st : b.getCourse().getRegisteredStudents()) {
            if (studentsOfA.contains(st)) {
                result.add(st);
            }
        }
        return result;
    }

    private String describe(Exam e) {
        return e.getCourse().getCourseCode() + " (Slot " + e.getTimeSlot().getSlotNumber() + ")";
    }
}