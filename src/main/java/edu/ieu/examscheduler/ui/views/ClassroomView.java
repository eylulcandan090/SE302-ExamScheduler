package edu.ieu.examscheduler.ui.views;

import edu.ieu.examscheduler.model.*;
import java.util.ArrayList;
import java.util.List;

/** View by classroom (FR5): every time slot of the period is listed; unused ones are "Free". */
public class ClassroomView extends ScheduleView {

    public ClassroomView() {
        super("classroom", "Day", "Time Slot", "Start Time", "Course", "Students");
    }

    @Override
    protected List<String> loadItems() {
        return dm.getClassrooms().stream().map(Classroom::getName).sorted().toList();
    }

    @Override
    protected List<List<String>> rowsFor(String name, Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
        Classroom room = dm.getClassrooms().stream()
                .filter(c -> c.getName().equals(name)).findFirst().orElse(null);
        ExamPeriod period = dm.getExamPeriod();
        if (room == null || period == null) {
            return rows;
        }
        List<Exam> exams = schedule.getExamsByClassroom(room);
        for (TimeSlot t : period.generateTimeSlots()) {
            Exam found = exams.stream()
                    .filter(e -> sameSlot(e.getTimeSlot(), t)).findFirst().orElse(null);
            if (found == null) {
                rows.add(row(t.getDay(), t.getSlotNumber(), t.getStartTime(), "Free", ""));
            } else {
                rows.add(row(t.getDay(), t.getSlotNumber(), t.getStartTime(),
                        found.getCourse().getCourseCode(), studentsIn(found, room)));
            }
        }
        return rows;
    }
}
