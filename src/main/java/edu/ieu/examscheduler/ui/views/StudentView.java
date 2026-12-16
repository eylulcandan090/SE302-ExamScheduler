package edu.ieu.examscheduler.ui.views;

import edu.ieu.examscheduler.model.*;
import java.util.ArrayList;
import java.util.List;

/** View by student (FR6): only the classroom in which THIS student is seated is shown. */
public class StudentView extends ScheduleView {

    public StudentView() {
        super("student", "Course", "Day", "Time Slot", "Start Time", "Classroom");
    }

    @Override
    protected List<String> loadItems() {
        return dm.getStudents().stream().map(Student::getStudentId).sorted().toList();
    }

    @Override
    protected List<List<String>> rowsFor(String id, Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
        Student student = dm.getStudents().stream()
                .filter(s -> s.getStudentId().equals(id)).findFirst().orElse(null);
        if (student == null) {
            return rows;
        }
        List<Exam> exams = new ArrayList<>(schedule.getExamsByStudent(student));
        exams.sort(BY_TIME);
        for (Exam e : exams) {
            TimeSlot t = e.getTimeSlot();
            Classroom room = e.getClassroomOf(student);
            rows.add(row(e.getCourse().getCourseCode(), t.getDay(), t.getSlotNumber(),
                    t.getStartTime(), room == null ? "-" : room.getName()));
        }
        return rows;
    }

    @Override
    protected String emptyMessage() {
        return "This student has no exams.";
    }
}
