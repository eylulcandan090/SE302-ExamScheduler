package edu.ieu.examscheduler.ui.views;

import edu.ieu.examscheduler.model.*;


import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

/** View by day (FR7): exams grouped under the time slots of the selected day. */
public class DayView extends ScheduleView {

    public DayView() {
        super("day", "Time Slot", "Start Time", "Course", "Classroom", "Students");
    }

    @Override
    protected List<String> loadItems() {
        ExamPeriod period = dm.getExamPeriod();
        if (period == null) {
            return List.of();
        }
        return IntStream.rangeClosed(1, period.getNumberOfDays()).mapToObj(d -> "Day " + d).toList();
    }

    @Override
    protected List<List<String>> rowsFor(String item, Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
        ExamPeriod period = dm.getExamPeriod();
        if (period == null) {
            return rows;
        }
        int day = Integer.parseInt(item.substring("Day ".length()));
        List<Exam> exams = schedule.getExamsByDay(day);

        List<TimeSlot> slots = period.generateTimeSlots().stream()
                .filter(t -> t.getDay() == day)
                .sorted(Comparator.comparingInt(TimeSlot::getSlotNumber))
                .toList();

        for (TimeSlot t : slots) {
            List<Exam> inSlot = exams.stream().filter(e -> sameSlot(e.getTimeSlot(), t)).toList();
            if (inSlot.isEmpty()) {
                rows.add(row(t.getSlotNumber(), t.getStartTime(), "(empty)", "", ""));
                continue;
            }
            for (Exam e : inSlot) {
                for (Classroom room : e.getClassrooms()) {
                    rows.add(row(t.getSlotNumber(), t.getStartTime(),
                            e.getCourse().getCourseCode(), room.getName(), studentsIn(e, room)));
                }
            }
        }
        return rows;
    }
}
