package edu.ieu.examscheduler.Database;

/**
 * Thrown when the embedded SQLite database cannot be opened, read or written.
 * The message is written for the user (see Design Document, Section 2.2.8).
 */
public class DatabaseException extends RuntimeException {

    public DatabaseException(String message) {
        super(message);
    }

    public DatabaseException(String message, Throwable cause) {
        super(message, cause);
    }
}