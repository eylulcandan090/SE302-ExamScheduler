package edu.ieu.examscheduler.data;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DataManager {

    private static DataManager instance;

    private final List<Student> students = new ArrayList<>();
    private final List<Course> courses = new ArrayList<>();
    private final List<Classroom> classrooms = new ArrayList<>();
    private ExamPeriod examPeriod;
    private Schedule currentSchedule;

    private DataManager() {
    }

    public static DataManager getInstance() {
        if (instance == null) {
            instance = new DataManager();
        }
        return instance;
    }

    public List<Student> getStudents() {
        return Collections.unmodifiableList(students);
    }

    public void setStudents(List<Student> newStudents) {
        students.clear();
        students.addAll(newStudents);
    }

    public List<Course> getCourses() {
        return Collections.unmodifiableList(courses);
    }

    public void setCourses(List<Course> newCourses) {
        courses.clear();
        courses.addAll(newCourses);
    }

    public List<Classroom> getClassrooms() {
        return Collections.unmodifiableList(classrooms);
    }

    public void setClassrooms(List<Classroom> newClassrooms) {
        classrooms.clear();
        classrooms.addAll(newClassrooms);
    }

    public ExamPeriod getExamPeriod() {
        return examPeriod;
    }

    public void setExamPeriod(ExamPeriod p) {
        this.examPeriod = p;
    }

    public Schedule getCurrentSchedule() {
        return currentSchedule;
    }

    public void setCurrentSchedule(Schedule s) {
        this.currentSchedule = s;
    }

    public void markScheduleOutdated() {
        if (currentSchedule == null) {
            return;
        }
        if (refersToRemovedItem(currentSchedule)) {
            currentSchedule = null;
        } else {
            currentSchedule.setOutdated(true);
        }
    }

    private boolean refersToRemovedItem(Schedule s) {
        for (Exam exam : s.getExams()) {
            if (!courses.contains(exam.getCourse())) {
                return true;
            }
            if (!classrooms.containsAll(exam.getClassrooms())) {
                return true;
            }
            if (!students.containsAll(exam.getSeating().keySet())) {
                return true;
            }
            if (!isInExamPeriod(exam.getTimeSlot())) {
                return true;
            }
        }
        return false;
    }

    private boolean isInExamPeriod(TimeSlot t) {
        if (t == null || examPeriod == null) {
            return false;
        }
        return t.getDay() <= examPeriod.getNumberOfDays()
                && t.getSlotNumber() <= examPeriod.getSlotsPerDay();
    }
}
