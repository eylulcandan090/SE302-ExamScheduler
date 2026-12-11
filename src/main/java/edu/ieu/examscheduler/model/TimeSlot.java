package edu.ieu.examscheduler.model;

import java.time.LocalTime;
import java.util.Objects;

public class TimeSlot {

    private final int day;
    private final int slotNumber;
    private final LocalTime startTime;

    public TimeSlot(int day, int slotNumber, LocalTime startTime) {
        this.day = day;
        this.slotNumber = slotNumber;
        this.startTime = startTime;
    }

    public int getDay() {
        return day;
    }

    public int getSlotNumber() {
        return slotNumber;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public boolean isSameDay(TimeSlot other) {
        return this.day == other.day;
    }

    public boolean isConsecutive(TimeSlot other) {
        return isSameDay(other) && Math.abs(this.slotNumber - other.slotNumber) == 1;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof TimeSlot)) {
            return false;
        }
        TimeSlot other = (TimeSlot) o;
        return day == other.day && slotNumber == other.slotNumber;
    }

    @Override
    public int hashCode() {
        return Objects.hash(day, slotNumber);
    }

    @Override
    public String toString() {
        return "Day " + day + ", Slot " + slotNumber + " (" + startTime + ")";
    }
}
