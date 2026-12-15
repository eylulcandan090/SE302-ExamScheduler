package edu.ieu.examscheduler.model;


import edu.ieu.examscheduler.Database.DatabaseManager;
import edu.ieu.examscheduler.data.DataManager;

import edu.ieu.examscheduler.model.Classroom;
import edu.ieu.examscheduler.model.Course;
import edu.ieu.examscheduler.model.Exam;
import edu.ieu.examscheduler.model.ExamPeriod;
import edu.ieu.examscheduler.model.Schedule;
import edu.ieu.examscheduler.model.Student;
import edu.ieu.examscheduler.model.TimeSlot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;


class DatabaseManagerTest {

    @TempDir
    Path tempDir;

    private DataManager dm;
    private DatabaseManager db;
    private Path dbFile;

    @BeforeEach
    void setUp() {
        dm = DataManager.getInstance();
        resetDataManager();
        dbFile = tempDir.resolve("test.db");
        db = new DatabaseManager(dbFile.toString());
        db.initializeDatabase();
    }

    private void resetDataManager() {
        dm.setCurrentSchedule(null);
        dm.setExamPeriod(null);
        dm.setStudents(List.of());
        dm.setCourses(List.of());
        dm.setClassrooms(List.of());
    }

    private ExamPeriod period(int days) {
        return new ExamPeriod(days, 3, List.of(LocalTime.of(9, 0), LocalTime.of(13, 0), LocalTime.of(16, 0)));
    }





}