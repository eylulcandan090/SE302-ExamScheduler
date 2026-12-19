package edu.ieu.examscheduler.io;

import com.lowagie.text.Document;
import com.lowagie.text.DocumentException;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;

import java.awt.Color;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.OutputStream;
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
 * Exports a {@link Schedule} to CSV and PDF files matching the four UI views:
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

    private static final Color TITLE_COLOR = new Color(33, 37, 41);
    private static final Color SUBTITLE_COLOR = new Color(90, 98, 106);
    private static final Color HEADER_BG_COLOR = new Color(45, 55, 72);
    private static final Color ALT_ROW_BG_COLOR = new Color(245, 247, 250);
    private static final Color BORDER_COLOR = new Color(210, 215, 220);
    private static final Color WARNING_BG_COLOR = new Color(255, 243, 205);
    private static final Color WARNING_BORDER_COLOR = new Color(230, 184, 77);
    private static final Color WARNING_TEXT_COLOR = new Color(115, 72, 0);

    private record ViewTable(String title, List<String> headers, List<List<String>> rows, float[] columnWeights) {
    }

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
        String normalizedView = validateAndNormalizeInputs(s, view, path);
        ViewTable table = buildViewTable(s, normalizedView);
        Path outputPath = prepareOutputPath(path);

        try (BufferedWriter writer = Files.newBufferedWriter(outputPath, StandardCharsets.UTF_8)) {
            writeCsvRow(writer, table.headers());
            for (List<String> row : table.rows()) {
                writeCsvRow(writer, row);
            }
        }
    }

    /**
     * Exports the given schedule to a printable A4 PDF file formatted for the specified view.
     *
     * @param s    the schedule to export; must not be {@code null}
     * @param view the view name ({@code "course"}, {@code "classroom"}, {@code "student"}, or {@code "day"}),
     *             case-insensitive; must not be {@code null} or blank
     * @param path the destination file path; must not be {@code null} or blank
     * @throws IllegalArgumentException if any argument is invalid or {@code view} is unsupported
     * @throws IOException              if creating directories or writing the PDF file fails
     */
    public void exportToPDF(Schedule s, String view, String path) throws IOException {
        String normalizedView = validateAndNormalizeInputs(s, view, path);
        ViewTable table = buildViewTable(s, normalizedView);
        Path outputPath = prepareOutputPath(path);

        try (OutputStream out = Files.newOutputStream(outputPath)) {
            Document document = new Document(PageSize.A4, 36, 36, 36, 36);
            PdfWriter.getInstance(document, out);
            document.open();
            try {
                writePdfContent(document, s, table);
            } finally {
                if (document.isOpen()) {
                    document.close();
                }
            }
        } catch (DocumentException e) {
            throw new IOException("Failed to generate PDF file: " + e.getMessage(), e);
        }
    }

    private void writePdfContent(Document document, Schedule schedule, ViewTable table) throws DocumentException {
        Font titleFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16, TITLE_COLOR);
        Font subtitleFont = FontFactory.getFont(FontFactory.HELVETICA, 10, SUBTITLE_COLOR);
        Font warningFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9.5f, WARNING_TEXT_COLOR);
        Font headerFont = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, Color.WHITE);
        Font bodyFont = FontFactory.getFont(FontFactory.HELVETICA, 9.5f, TITLE_COLOR);

        Paragraph title = new Paragraph(table.title(), titleFont);
        title.setSpacingAfter(4f);
        document.add(title);

        ExamPeriod period = schedule.getExamPeriod();
        int totalSlots = period.getNumberOfDays() * period.getSlotsPerDay();
        String metadataText = String.format(Locale.ROOT,
                "Exam Period: %d day(s), %d slot(s) per day (%d total slots)",
                period.getNumberOfDays(), period.getSlotsPerDay(), totalSlots);
        Paragraph metadata = new Paragraph(metadataText, subtitleFont);
        metadata.setSpacingAfter(schedule.isOutdated() ? 8f : 12f);
        document.add(metadata);

        if (schedule.isOutdated()) {
            PdfPTable warningBox = new PdfPTable(1);
            warningBox.setWidthPercentage(100f);
            warningBox.setSpacingAfter(12f);

            PdfPCell warningCell = new PdfPCell(new Phrase(
                    "Warning: This schedule is outdated because data or the exam period has changed since it was generated.",
                    warningFont));
            warningCell.setBackgroundColor(WARNING_BG_COLOR);
            warningCell.setBorderColor(WARNING_BORDER_COLOR);
            warningCell.setBorderWidth(1f);
            warningCell.setPaddingTop(6f);
            warningCell.setPaddingBottom(6f);
            warningCell.setPaddingLeft(8f);
            warningCell.setPaddingRight(8f);
            warningBox.addCell(warningCell);
            document.add(warningBox);
        }

        int columnCount = table.headers().size();
        PdfPTable pdfTable = new PdfPTable(columnCount);
        pdfTable.setWidthPercentage(100f);
        pdfTable.setWidths(table.columnWeights());
        pdfTable.setHeaderRows(1);

        for (String header : table.headers()) {
            PdfPCell headerCell = new PdfPCell(new Phrase(header, headerFont));
            headerCell.setBackgroundColor(HEADER_BG_COLOR);
            headerCell.setBorderColor(HEADER_BG_COLOR);
            headerCell.setHorizontalAlignment(Element.ALIGN_LEFT);
            headerCell.setVerticalAlignment(Element.ALIGN_MIDDLE);
            headerCell.setPaddingTop(7f);
            headerCell.setPaddingBottom(7f);
            headerCell.setPaddingLeft(6f);
            headerCell.setPaddingRight(6f);
            pdfTable.addCell(headerCell);
        }

        if (table.rows().isEmpty()) {
            PdfPCell emptyCell = new PdfPCell(new Phrase("No schedule entries to display.", subtitleFont));
            emptyCell.setColspan(columnCount);
            emptyCell.setHorizontalAlignment(Element.ALIGN_CENTER);
            emptyCell.setBorderColor(BORDER_COLOR);
            emptyCell.setPaddingTop(10f);
            emptyCell.setPaddingBottom(10f);
            pdfTable.addCell(emptyCell);
        } else {
            for (int rowIndex = 0; rowIndex < table.rows().size(); rowIndex++) {
                List<String> row = table.rows().get(rowIndex);
                Color rowBackground = (rowIndex % 2 == 1) ? ALT_ROW_BG_COLOR : Color.WHITE;
                for (String value : row) {
                    PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, bodyFont));
                    cell.setBackgroundColor(rowBackground);
                    cell.setBorderColor(BORDER_COLOR);
                    cell.setHorizontalAlignment(Element.ALIGN_LEFT);
                    cell.setVerticalAlignment(Element.ALIGN_MIDDLE);
                    cell.setPaddingTop(5f);
                    cell.setPaddingBottom(5f);
                    cell.setPaddingLeft(6f);
                    cell.setPaddingRight(6f);
                    pdfTable.addCell(cell);
                }
            }
        }

        document.add(pdfTable);
    }

    private static String validateAndNormalizeInputs(Schedule s, String view, String path) {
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
        return switch (normalizedView) {
            case "course", "classroom", "student", "day" -> normalizedView;
            default -> throw new IllegalArgumentException("Unsupported view: " + view);
        };
    }

    private static Path prepareOutputPath(String path) throws IOException {
        Path outputPath = Path.of(path);
        Path parent = outputPath.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        return outputPath;
    }

    private ViewTable buildViewTable(Schedule schedule, String normalizedView) {
        return switch (normalizedView) {
            case "course" -> new ViewTable(
                    "Exam Schedule - By Course",
                    List.of("Course", "Day", "Time Slot", "Start Time", "Classroom", "Students"),
                    buildCourseRows(schedule),
                    new float[]{2.2f, 1.0f, 1.3f, 1.5f, 2.2f, 1.3f});
            case "classroom" -> new ViewTable(
                    "Exam Schedule - By Classroom",
                    List.of("Classroom", "Day", "Time Slot", "Start Time", "Course", "Students"),
                    buildClassroomRows(schedule),
                    new float[]{2.2f, 1.0f, 1.3f, 1.5f, 2.2f, 1.3f});
            case "student" -> new ViewTable(
                    "Exam Schedule - By Student",
                    List.of("Student", "Course", "Day", "Time Slot", "Start Time", "Classroom"),
                    buildStudentRows(schedule),
                    new float[]{2.2f, 2.0f, 1.0f, 1.2f, 1.5f, 2.1f});
            case "day" -> new ViewTable(
                    "Exam Schedule - By Day",
                    List.of("Day", "Time Slot", "Start Time", "Course", "Classroom", "Students"),
                    buildDayRows(schedule),
                    new float[]{1.0f, 1.3f, 1.5f, 2.2f, 2.2f, 1.3f});
            default -> throw new IllegalArgumentException("Unsupported view: " + normalizedView);
        };
    }

    private List<List<String>> buildCourseRows(Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
        List<Exam> exams = new ArrayList<>(schedule.getExams());
        exams.sort(Comparator.comparing(e -> e.getCourse().getCourseCode()));

        for (Exam exam : exams) {
            TimeSlot slot = exam.getTimeSlot();
            String day = slot == null ? "" : String.valueOf(slot.getDay());
            String slotNumber = slot == null ? "" : String.valueOf(slot.getSlotNumber());
            String startTime = slot == null ? "" : formatTime(slot.getStartTime());
            String courseCode = exam.getCourse().getCourseCode();

            for (Classroom room : exam.getClassrooms()) {
                rows.add(List.of(
                        courseCode,
                        day,
                        slotNumber,
                        startTime,
                        room.getName(),
                        String.valueOf(countStudentsInRoom(exam, room))));
            }
        }
        return rows;
    }

    private List<List<String>> buildClassroomRows(Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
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
                    rows.add(List.of(room.getName(), day, slotNumber, startTime, "Free", ""));
                } else {
                    rows.add(List.of(
                            room.getName(),
                            day,
                            slotNumber,
                            startTime,
                            found.getCourse().getCourseCode(),
                            String.valueOf(countStudentsInRoom(found, room))));
                }
            }
        }
        return rows;
    }

    private List<List<String>> buildStudentRows(Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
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

                rows.add(List.of(
                        student.getStudentId(),
                        exam.getCourse().getCourseCode(),
                        day,
                        slotNumber,
                        startTime,
                        roomName));
            }
        }
        return rows;
    }

    private List<List<String>> buildDayRows(Schedule schedule) {
        List<List<String>> rows = new ArrayList<>();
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
                    rows.add(List.of(dayText, slotNumber, startTime, "(empty)", "", ""));
                    continue;
                }

                for (Exam exam : inSlot) {
                    String courseCode = exam.getCourse().getCourseCode();
                    for (Classroom room : exam.getClassrooms()) {
                        rows.add(List.of(
                                dayText,
                                slotNumber,
                                startTime,
                                courseCode,
                                room.getName(),
                                String.valueOf(countStudentsInRoom(exam, room))));
                    }
                }
            }
        }
        return rows;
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

    private static void writeCsvRow(BufferedWriter writer, List<String> fields) throws IOException {
        for (int i = 0; i < fields.size(); i++) {
            if (i > 0) {
                writer.write(',');
            }
            writer.write(escapeCsv(fields.get(i)));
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
