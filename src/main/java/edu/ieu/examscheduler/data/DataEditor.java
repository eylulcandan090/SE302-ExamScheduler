package edu.ieu.examscheduler.data;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;

import java.util.ArrayList;
import java.util.List;

/**
 * Adds, edits and deletes classrooms, courses, students and registrations by hand (FR9).
 * Every method returns null on success, or an error message if the change was rejected.
 * After every successful change the schedule is marked as outdated (or discarded if it
 * refers to a removed item). Saving to the database is done by the caller.
 */
public class DataEditor {

    private final DataManager dm;

    public DataEditor() {
        this(DataManager.getInstance());
    }

    public DataEditor(DataManager dm) {
        this.dm = dm;
    }

    // classrooms

    public String addClassroom(String name, int capacity) {
        String n = clean(name);
        if (n.isEmpty()) {
            return "The classroom name must not be empty.";
        }
        if (capacity <= 0) {
            return "The capacity must be a positive number.";
        }
        if (findClassroom(n) != null) {
            return "A classroom named " + n + " already exists.";
        }
        List<Classroom> list = new ArrayList<>(dm.getClassrooms());
        list.add(new Classroom(n, capacity));
        dm.setClassrooms(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String editClassroomCapacity(String name, int capacity) {
        Classroom old = findClassroom(name);
        if (old == null) {
            return "Classroom " + name + " was not found.";
        }
        if (capacity <= 0) {
            return "The capacity must be a positive number.";
        }
        List<Classroom> list = new ArrayList<>(dm.getClassrooms());
        list.set(list.indexOf(old), new Classroom(old.getName(), capacity));
        dm.setClassrooms(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String deleteClassroom(String name) {
        Classroom old = findClassroom(name);
        if (old == null) {
            return "Classroom " + name + " was not found.";
        }
        List<Classroom> list = new ArrayList<>(dm.getClassrooms());
        list.remove(old);
        dm.setClassrooms(list);
        dm.markScheduleOutdated();
        return null;
    }

    // courses

    public String addCourse(String code) {
        String c = clean(code);
        if (c.isEmpty()) {
            return "The course code must not be empty.";
        }
        if (findCourse(c) != null) {
            return "Course " + c + " already exists.";
        }
        List<Course> list = new ArrayList<>(dm.getCourses());
        list.add(new Course(c));
        dm.setCourses(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String renameCourse(String oldCode, String newCode) {
        Course old = findCourse(oldCode);
        String c = clean(newCode);
        if (old == null) {
            return "Course " + oldCode + " was not found.";
        }
        if (c.isEmpty()) {
            return "The course code must not be empty.";
        }
        if (c.equals(old.getCourseCode())) {
            return null;
        }
        if (findCourse(c) != null) {
            return "Course " + c + " already exists.";
        }
        Course renamed = new Course(c);
        for (Student s : old.getRegisteredStudents()) {
            s.removeCourse(old);
            s.addCourse(renamed);
            renamed.addStudent(s);
        }
        List<Course> list = new ArrayList<>(dm.getCourses());
        list.set(list.indexOf(old), renamed);
        dm.setCourses(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String deleteCourse(String code) {
        Course old = findCourse(code);
        if (old == null) {
            return "Course " + code + " was not found.";
        }
        for (Student s : old.getRegisteredStudents()) {
            s.removeCourse(old);
        }
        List<Course> list = new ArrayList<>(dm.getCourses());
        list.remove(old);
        dm.setCourses(list);
        dm.markScheduleOutdated();
        return null;
    }

    // -------------------------------------------------------------- students

    public String addStudent(String id) {
        String i = clean(id);
        if (i.isEmpty()) {
            return "The student ID must not be empty.";
        }
        if (findStudent(i) != null) {
            return "Student " + i + " already exists.";
        }
        List<Student> list = new ArrayList<>(dm.getStudents());
        list.add(new Student(i));
        dm.setStudents(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String renameStudent(String oldId, String newId) {
        Student old = findStudent(oldId);
        String i = clean(newId);
        if (old == null) {
            return "Student " + oldId + " was not found.";
        }
        if (i.isEmpty()) {
            return "The student ID must not be empty.";
        }
        if (i.equals(old.getStudentId())) {
            return null;
        }
        if (findStudent(i) != null) {
            return "Student " + i + " already exists.";
        }
        Student renamed = new Student(i);
        for (Course c : old.getCourses()) {
            c.removeStudent(old);
            c.addStudent(renamed);
            renamed.addCourse(c);
        }
        List<Student> list = new ArrayList<>(dm.getStudents());
        list.set(list.indexOf(old), renamed);
        dm.setStudents(list);
        dm.markScheduleOutdated();
        return null;
    }

    public String deleteStudent(String id) {
        Student old = findStudent(id);
        if (old == null) {
            return "Student " + id + " was not found.";
        }
        for (Course c : old.getCourses()) {
            c.removeStudent(old);
        }
        List<Student> list = new ArrayList<>(dm.getStudents());
        list.remove(old);
        dm.setStudents(list);
        dm.markScheduleOutdated();
        return null;
    }

    // --------------------------------------------------------- registrations

    public String addRegistration(String courseCode, String studentId) {
        Course c = findCourse(courseCode);
        Student s = findStudent(studentId);
        if (c == null) {
            return "Course " + courseCode + " was not found.";
        }
        if (s == null) {
            return "Student " + studentId + " was not found.";
        }
        if (c.getRegisteredStudents().contains(s)) {
            return s.getStudentId() + " is already registered to " + c.getCourseCode() + ".";
        }
        c.addStudent(s);
        s.addCourse(c);
        dm.markScheduleOutdated();
        return null;
    }

    public String removeRegistration(String courseCode, String studentId) {
        Course c = findCourse(courseCode);
        Student s = findStudent(studentId);
        if (c == null || s == null || !c.getRegisteredStudents().contains(s)) {
            return studentId + " is not registered to " + courseCode + ".";
        }
        c.removeStudent(s);
        s.removeCourse(c);
        dm.markScheduleOutdated();
        return null;
    }

    // ------------------------------------------- used by the current schedule

    /** True if deleting this classroom would discard the current schedule. */
    public boolean isClassroomInSchedule(String name) {
        Schedule s = dm.getCurrentSchedule();
        Classroom room = findClassroom(name);
        return s != null && room != null && !s.getExamsByClassroom(room).isEmpty();
    }

    /** True if deleting or renaming this course would discard the current schedule. */
    public boolean isCourseInSchedule(String code) {
        Schedule s = dm.getCurrentSchedule();
        Course c = findCourse(code);
        return s != null && c != null && s.getExamByCourse(c) != null;
    }

    /** True if deleting or renaming this student would discard the current schedule. */
    public boolean isStudentInSchedule(String id) {
        Schedule s = dm.getCurrentSchedule();
        Student st = findStudent(id);
        if (s == null || st == null) {
            return false;
        }
        for (Exam e : s.getExams()) {
            if (e.getSeating().containsKey(st)) {
                return true;
            }
        }
        return false;
    }

    // ----------------------------------------------------------------- find

    public Classroom findClassroom(String name) {
        String n = clean(name);
        for (Classroom r : dm.getClassrooms()) {
            if (r.getName().equals(n)) {
                return r;
            }
        }
        return null;
    }

    public Course findCourse(String code) {
        String c = clean(code);
        for (Course course : dm.getCourses()) {
            if (course.getCourseCode().equals(c)) {
                return course;
            }
        }
        return null;
    }

    public Student findStudent(String id) {
        String i = clean(id);
        for (Student s : dm.getStudents()) {
            if (s.getStudentId().equals(i)) {
                return s;
            }
        }
        return null;
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }
}