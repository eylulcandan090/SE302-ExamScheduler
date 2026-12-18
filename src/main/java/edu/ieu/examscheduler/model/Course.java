package edu.ieu.examscheduler.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

public class Course {

    private final String courseCode;
    private final List<Student> registeredStudents = new ArrayList<>();

    public Course(String courseCode) {
        this.courseCode = courseCode;
    }

    public String getCourseCode() {
        return courseCode;
    }

    public List<Student> getRegisteredStudents() {
        return Collections.unmodifiableList(registeredStudents);
    }

    public int getStudentCount() {
        return registeredStudents.size();
    }

    public void addStudent(Student s) {
        if (!registeredStudents.contains(s)) {
            registeredStudents.add(s);
        }
    }

    public boolean removeStudent(Student s) {
        return registeredStudents.remove(s);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Course)) {
            return false;
        }
        return courseCode.equals(((Course) o).courseCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(courseCode);
    }

    @Override
    public String toString() {
        return courseCode;
    }
}