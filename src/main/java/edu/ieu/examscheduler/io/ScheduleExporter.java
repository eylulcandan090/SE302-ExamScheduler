package edu.ieu.examscheduler.io;

import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Exports a {@link Schedule} to CSV files matching the four UI views:
 * by course (FR4), by classroom (FR5), by student (FR6), and by day (FR7).
 */
public class ScheduleExporter {

    private static final Comparator<Exam> BY_TIME_THEN_COURSE = Comparator.comparing(
            Exam::getTimeSlot,
            Comparator.nullsLast(
                    Comparator.comparingInt(TimeSlot::getDay)
                            .thenComparingInt(TimeSlot::getSlotNumber)))
            .thenComparing(e -> e.getCourse().getCourseCode());

    private static final Comparator<TimeSlot> BY_DAY_THEN_SLOT = Comparator
            .comparingInt(TimeSlot::getDay)
            .thenComparingInt(TimeSlot::getSlotNumber);

    /**
     * Exports the given schedule to a UTF-8 CSV file formatted for the specified view.
     *
     * @param s    the schedule to export; must not be {@code null}
     * @param view the view name ({@code "course"}, {@code "classroom"}, {@code "student"}, or {@code "day"}),
     *             case-insensitive; must not be {@code null} or blank
     * @param path the destination file path; must not be {@code null} or blank
     * @throws IllegalArgumentException if any argument is invalid or {@code view} is unsupported
     * @throws IOException              if creating directories or writing the file fails
     */
    public void exportToCSV(Schedule s, String view, String path) throws IOException {
        if (s == null) {
            throw new IllegalArgumentException("Schedule cannot be null.");
        }
        if (view == null || view.isBlank()) {
            throw new IllegalArgumentException("View cannot be null or blank.");
        }
        if (path == null || path.isBlank()) {
            throw new IllegalArgumentException("Output path cannot be null or blank.");
        }

        String normalizedView = view.trim().toLowerCase(Locale.ROOT);
        switch (normalizedView) {
            case "course", "classroom", "student", "day" -> {
                // Supported view
            }
            default -> throw new IllegalArgumentException("Unsupported view: " + view);
        }

        Path outputPath = Path.of(path);
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            switch (normalizedView) {
                case "course" -> writeCourseView(writer, s);
                case "classroom" -> writeClassroomView(writer, s);
                case "student" -> writeStudentView(writer, s);
                case "day" -> writeDayView(writer, s);
                default -> throw new IllegalArgumentException("Unsupported view: " + view);
            }
        }
    }

    private void writeCourseView(BufferedWriter writer, Schedule schedule) throws IOException {
        writeRow(writer, "Course", "Day", "Time Slot", "Start Time", "Classroom", "Students");

        List<Exam> exams = new ArrayList<>(schedule.getExams());
        exams.sort(Comparator.comparing(e -> e.getCourse().getCourseCode()));

        for (Exam exam : exams) {
            TimeSlot slot = exam.getTimeSlot();
            String day = slot == null ? "" : String.valueOf(slot.getDay());
            String slotNumber = slot == null ? "" : String.valueOf(slot.getSlotNumber());
            String startTime = slot == null ? "" : formatTime(slot.getStartTime());
            String courseCode = exam.getCourse().getCourseCode();

            for (Classroom room : exam.getClassrooms()) {
                writeRow(writer,
                        courseCode,
                        day,
                        slotNumber,
                        startTime,
                        room.getName(),
                        String.valueOf(countStudentsInRoom(exam, room)));
            }
        }
    }

    private void writeClassroomView(BufferedWriter writer, Schedule schedule) throws IOException {
        writeRow(writer, "Classroom", "Day", "Time Slot", "Start Time", "Course", "Students");

        List<Classroom> classrooms = resolveClassrooms(schedule);
        List<TimeSlot> allSlots = new ArrayList<>(schedule.getExamPeriod().generateTimeSlots());
        allSlots.sort(BY_DAY_THEN_SLOT);

        for (Classroom room : classrooms) {
            List<Exam> roomExams = schedule.getExamsByClassroom(room);
            for (TimeSlot slot : allSlots) {
                Exam found = null;
                for (Exam exam : roomExams) {
                    if (slot.equals(exam.getTimeSlot())) {
                        found = exam;
                        break;
                    }
                }
                String day = String.valueOf(slot.getDay());
                String slotNumber = String.valueOf(slot.getSlotNumber());
                String startTime = formatTime(slot.getStartTime());
                if (found == null) {
                    writeRow(writer, room.getName(), day, slotNumber, startTime, "Free", "");
                } else {
                    writeRow(writer,
                            room.getName(),
                            day,
                            slotNumber,
                            startTime,
                            found.getCourse().getCourseCode(),
                            String.valueOf(countStudentsInRoom(found, room)));
                }
            }
        }
    }

    private void writeStudentView(BufferedWriter writer, Schedule schedule) throws IOException {
        writeRow(writer, "Student", "Course", "Day", "Time Slot", "Start Time", "Classroom");

        List<Student> students = resolveStudents(schedule);
        for (Student student : students) {
            List<Exam> exams = new ArrayList<>(schedule.getExamsByStudent(student));
            exams.sort(BY_TIME_THEN_COURSE);
            for (Exam exam : exams) {
                TimeSlot slot = exam.getTimeSlot();
                String day = slot == null ? "" : String.valueOf(slot.getDay());
                String slotNumber = slot == null ? "" : String.valueOf(slot.getSlotNumber());
                String startTime = slot == null ? "" : formatTime(slot.getStartTime());
                Classroom assignedRoom = exam.getClassroomOf(student);
                String roomName = assignedRoom == null ? "-" : assignedRoom.getName();

                writeRow(writer,
                        student.getStudentId(),
                        exam.getCourse().getCourseCode(),
                        day,
                        slotNumber,
                        startTime,
                        roomName);
            }
        }
    }

    private void writeDayView(BufferedWriter writer, Schedule schedule) throws IOException {
        writeRow(writer, "Day", "Time Slot", "Start Time", "Course", "Classroom", "Students");

        int numberOfDays = schedule.getExamPeriod().getNumberOfDays();
        List<TimeSlot> allSlots = schedule.getExamPeriod().generateTimeSlots();

        for (int day = 1; day <= numberOfDays; day++) {
            final int currentDay = day;
            List<TimeSlot> daySlots = allSlots.stream()
                    .filter(t -> t.getDay() == currentDay)
                    .sorted(Comparator.comparingInt(TimeSlot::getSlotNumber))
                    .toList();

            for (TimeSlot slot : daySlots) {
                List<Exam> inSlot = new ArrayList<>(schedule.getExamsByTimeSlot(slot));
                inSlot.sort(Comparator.comparing(e -> e.getCourse().getCourseCode()));

                String dayText = String.valueOf(day);
                String slotNumber = String.valueOf(slot.getSlotNumber());
                String startTime = formatTime(slot.getStartTime());

                if (inSlot.isEmpty()) {
                    writeRow(writer, dayText, slotNumber, startTime, "(empty)", "", "");
                    continue;
                }

                for (Exam exam : inSlot) {
                    String courseCode = exam.getCourse().getCourseCode();
                    for (Classroom room : exam.getClassrooms()) {
                        writeRow(writer,
                                dayText,
                                slotNumber,
                                startTime,
                                courseCode,
                                room.getName(),
                                String.valueOf(countStudentsInRoom(exam, room)));
                    }
                }
            }
        }
    }

    private List<Classroom> resolveClassrooms(Schedule schedule) {
        List<Classroom> dmClassrooms = DataManager.getInstance().getClassrooms();
        List<Classroom> classrooms;
        if (!dmClassrooms.isEmpty()) {
            classrooms = new ArrayList<>(dmClassrooms);
        } else {
            Set<Classroom> derived = new LinkedHashSet<>();
            for (Exam exam : schedule.getExams()) {
                derived.addAll(exam.getClassrooms());
            }
            classrooms = new ArrayList<>(derived);
        }
        classrooms.sort(Comparator.comparing(Classroom::getName));
        return classrooms;
    }

    private List<Student> resolveStudents(Schedule schedule) {
        List<Student> dmStudents = DataManager.getInstance().getStudents();
        List<Student> students;
        if (!dmStudents.isEmpty()) {
            students = new ArrayList<>(dmStudents);
        } else {
            Set<Student> derived = new LinkedHashSet<>();
            for (Exam exam : schedule.getExams()) {
                derived.addAll(exam.getCourse().getRegisteredStudents());
            }
            students = new ArrayList<>(derived);
        }
        students.sort(Comparator.comparing(Student::getStudentId));
        return students;
    }

    private static int countStudentsInRoom(Exam exam, Classroom room) {
        Map<Student, Classroom> seating = exam.getSeating();
        if (seating.isEmpty()) {
            if (exam.getClassrooms().size() == 1 && exam.getClassrooms().contains(room)) {
                return exam.getCourse().getRegisteredStudents().size();
            }
            return 0;
        }
        int count = 0;
        for (Classroom assigned : seating.values()) {
            if (room.equals(assigned)) {
                count++;
            }
        }
        return count;
    }

    private static String formatTime(LocalTime time) {
        return time == null ? "" : time.toString();
    }

    private static void writeRow(BufferedWriter writer, String... fields) throws IOException {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(escapeCsv(fields[i]));
        }
        writer.write('\n');
    }

    private static String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        boolean needsQuoting = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ',' || c == '"' || c == '\n' || c == '\r') {
                needsQuoting = true;
                break;
            }
        }
        if (!needsQuoting) {
            return value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
