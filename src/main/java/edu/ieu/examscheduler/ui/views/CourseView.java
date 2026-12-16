package edu.ieu.examscheduler.ui.views;

import edu.ieu.examscheduler.model.*;
import java.util.ArrayList;
import java.util.List;

/** View by course (FR4): one row per classroom of the course's exam. */
public class CourseView extends ScheduleView {

    public CourseView() {
        super("course", "Day", "Time Slot", "Start Time", "Classroom", "Students");
    }

    @Override
    protected List<String> loadItems() {
        return dm.getCourses().stream().map(Course::getCourseCode).sorted().toList();
    }

    @Override
    protected List<List<String>> rowsFor(String code, Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
        Course course = dm.getCourses().stream()
                .filter(c -> c.getCourseCode().equals(code)).findFirst().orElse(null);
        if (course == null) {
            return rows;
        }
        Exam exam = schedule.getExamByCourse(course);
        if (exam == null) {
            return rows;
        }
        TimeSlot t = exam.getTimeSlot();
        for (Classroom room : exam.getClassrooms()) {
            rows.add(row(t.getDay(), t.getSlotNumber(), t.getStartTime(),
                    room.getName(), studentsIn(exam, room)));
        }
        return rows;
    }

    @Override
    protected String emptyMessage() {
        return "This course has no exam in the schedule.";
    }
}
