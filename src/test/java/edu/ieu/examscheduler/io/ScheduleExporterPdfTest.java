package edu.ieu.examscheduler.io;

import com.lowagie.text.pdf.PdfReader;
import com.lowagie.text.pdf.parser.PdfTextExtractor;
import edu.ieu.examscheduler.data.DataManager;
import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for PDF export in {@link ScheduleExporter} covering FR4–FR7, FR10, NFR4, and NFR7.
 */
class ScheduleExporterPdfTest {

    @TempDir
    Path tempDir;

    private ScheduleExporter exporter;
    private DataManager dm;

    private ExamPeriod period;
    private Classroom roomA;
    private Classroom roomB;
    private Classroom roomC;
    private Student s1;
    private Student s2;
    private Student s3;
    private Student s4;
    private Schedule schedule;

    @BeforeEach
    void setUp() {
        exporter = new ScheduleExporter();
        dm = DataManager.getInstance();
        clearDataManager();

        period = new ExamPeriod(2, 2, List.of(LocalTime.of(9, 0), LocalTime.of(13, 30)));
        roomA = new Classroom("Room_A", 2);
        roomB = new Classroom("Room_B", 2);
        roomC = new Classroom("Room_C", 5);

        s1 = new Student("S001");
        s2 = new Student("S002");
        s3 = new Student("S003");
        s4 = new Student("S004");

        // Crowded course split across 2 classrooms (Room_A: 2 students, Room_B: 1 student)
        Course course202 = new Course("SE202");
        register(course202, s1, s2, s3);

        Course course101 = new Course("CS101");
        register(course101, s1, s4);

        // Single-classroom course without seating map
        Course course303 = new Course("SE303");
        register(course303, s2, s4);

        Exam exam202 = new Exam(course202, new TimeSlot(1, 1, LocalTime.of(9, 0)), List.of(roomA, roomB));
        exam202.assignSeat(s1, roomA);
        exam202.assignSeat(s2, roomA);
        exam202.assignSeat(s3, roomB);

        Exam exam101 = new Exam(course101, new TimeSlot(2, 1, LocalTime.of(9, 0)), List.of(roomA));
        exam101.assignSeat(s1, roomA);
        exam101.assignSeat(s4, roomA);

        Exam exam303 = new Exam(course303, new TimeSlot(2, 2, LocalTime.of(13, 30)), List.of(roomB));

        schedule = new Schedule(period);
        schedule.addExam(exam303);
        schedule.addExam(exam202);
        schedule.addExam(exam101);
    }

    @AfterEach
    void tearDown() {
        clearDataManager();
    }

    private void clearDataManager() {
        dm.setClassrooms(List.of());
        dm.setCourses(List.of());
        dm.setStudents(List.of());
        dm.setExamPeriod(null);
        dm.setCurrentSchedule(null);
    }

    private static void register(Course course, Student... students) {
        for (Student student : students) {
            course.addStudent(student);
            student.addCourse(course);
        }
    }

    private static String assertValidPdfAndExtractText(Path pdfPath) throws IOException {
        assertTrue(Files.exists(pdfPath), "PDF file should exist: " + pdfPath);
        byte[] bytes = Files.readAllBytes(pdfPath);
        assertTrue(bytes.length > 5, "PDF file should not be empty.");
        String header = new String(bytes, 0, 5, StandardCharsets.US_ASCII);
        assertEquals("%PDF-", header, "PDF file must start with %PDF- magic bytes.");

        StringBuilder allText = new StringBuilder();
        try (PdfReader reader = new PdfReader(bytes)) {
            int pages = reader.getNumberOfPages();
            assertTrue(pages >= 1, "PDF should have at least one page.");
            PdfTextExtractor extractor = new PdfTextExtractor(reader);
            for (int page = 1; page <= pages; page++) {
                allText.append(extractor.getTextFromPage(page)).append('\n');
            }
        }
        return allText.toString();
    }

    @Test
    void exportCourseViewPdfContainsTitleMetadataAndSplitCourseRooms() throws Exception {
        Path out = tempDir.resolve("course.pdf");
        exporter.exportToPDF(schedule, "course", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.contains("Exam Schedule - By Course"));
        assertTrue(text.contains("2 day(s), 2 slot(s) per day"));
        assertTrue(text.contains("CS101"));
        assertTrue(text.contains("SE202"));
        assertTrue(text.contains("Room_A"));
        assertTrue(text.contains("Room_B"));
        assertTrue(text.contains("SE303"));
        assertFalse(text.contains("outdated"));
    }

    @Test
    void exportClassroomViewPdfIncludesAllRoomsAndFreeSlots() throws Exception {
        dm.setClassrooms(List.of(roomC, roomB, roomA));

        Path out = tempDir.resolve("classroom.pdf");
        exporter.exportToPDF(schedule, "classroom", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.contains("Exam Schedule - By Classroom"));
        assertTrue(text.contains("Room_A"));
        assertTrue(text.contains("Room_B"));
        assertTrue(text.contains("Room_C"));
        assertTrue(text.contains("Free"));
        assertTrue(text.contains("SE202"));
    }

    @Test
    void exportStudentViewPdfIncludesStudentsAssignedRoomsAndDashForUnseated() throws Exception {
        Path out = tempDir.resolve("student.pdf");
        exporter.exportToPDF(schedule, "student", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.contains("Exam Schedule - By Student"));
        assertTrue(text.contains("S001"));
        assertTrue(text.contains("S002"));
        assertTrue(text.contains("S003"));
        assertTrue(text.contains("S004"));
        assertTrue(text.contains("Room_A"));
        assertTrue(text.contains("Room_B"));
        assertTrue(text.contains("-"));
    }

    @Test
    void exportDayViewPdfIncludesSplitCourseAndEmptySlots() throws Exception {
        Path out = tempDir.resolve("day.pdf");
        exporter.exportToPDF(schedule, "day", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.contains("Exam Schedule - By Day"));
        assertTrue(text.contains("SE202"));
        assertTrue(text.contains("Room_A"));
        assertTrue(text.contains("Room_B"));
        assertTrue(text.contains("(empty)"));
    }

    @Test
    void exportOutdatedScheduleIncludesOutdatedWarning() throws Exception {
        schedule.setOutdated(true);
        Path out = tempDir.resolve("outdated.pdf");

        exporter.exportToPDF(schedule, "course", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.toLowerCase().contains("outdated"));
    }

    @Test
    void exportSupportsCaseInsensitiveViewNamesAndCreatesParentDirs() throws Exception {
        Path studentOut = tempDir.resolve("nested/student_mixed.pdf");
        Path dayOut = tempDir.resolve("nested/day_upper.pdf");
        Path courseOut = tempDir.resolve("nested/course_mixed.pdf");
        Path classroomOut = tempDir.resolve("nested/classroom_padded.pdf");

        exporter.exportToPDF(schedule, "Student", studentOut.toString());
        exporter.exportToPDF(schedule, "DAY", dayOut.toString());
        exporter.exportToPDF(schedule, "Course", courseOut.toString());
        exporter.exportToPDF(schedule, "  cLaSsRoOm  ", classroomOut.toString());

        assertTrue(assertValidPdfAndExtractText(studentOut).contains("Exam Schedule - By Student"));
        assertTrue(assertValidPdfAndExtractText(dayOut).contains("Exam Schedule - By Day"));
        assertTrue(assertValidPdfAndExtractText(courseOut).contains("Exam Schedule - By Course"));
        assertTrue(assertValidPdfAndExtractText(classroomOut).contains("Exam Schedule - By Classroom"));
    }

    @Test
    void exportEmptyScheduleProducesValidPdf() throws Exception {
        Schedule emptySchedule = new Schedule(period);
        Path out = tempDir.resolve("empty_course.pdf");

        exporter.exportToPDF(emptySchedule, "course", out.toString());

        String text = assertValidPdfAndExtractText(out);
        assertTrue(text.contains("Exam Schedule - By Course"));
        assertTrue(text.contains("No schedule entries to display."));
    }

    @Test
    void exportPdfRejectsInvalidInputsWithIllegalArgumentException() {
        Path out = tempDir.resolve("invalid.pdf");

        IllegalArgumentException nullSchedule = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(null, "course", out.toString()));
        assertEquals("Schedule cannot be null.", nullSchedule.getMessage());

        IllegalArgumentException nullView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(schedule, null, out.toString()));
        assertEquals("View cannot be null or blank.", nullView.getMessage());

        IllegalArgumentException blankView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(schedule, "   ", out.toString()));
        assertEquals("View cannot be null or blank.", blankView.getMessage());

        IllegalArgumentException unsupportedView = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(schedule, "weekly", out.toString()));
        assertEquals("Unsupported view: weekly", unsupportedView.getMessage());

        IllegalArgumentException nullPath = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(schedule, "course", null));
        assertEquals("Output path cannot be null or blank.", nullPath.getMessage());

        IllegalArgumentException blankPath = assertThrows(
                IllegalArgumentException.class,
                () -> exporter.exportToPDF(schedule, "course", "   "));
        assertEquals("Output path cannot be null or blank.", blankPath.getMessage());

        assertFalse(Files.exists(out), "No PDF file should be created when validation fails.");
    }
}
