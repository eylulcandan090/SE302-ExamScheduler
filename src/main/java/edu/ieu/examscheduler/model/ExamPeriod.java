package edu.ieu.examscheduler.model;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ExamPeriod {

    private final int numberOfDays;
    private final int slotsPerDay;
    private final List<LocalTime> slotStartTimes;

    public ExamPeriod(int numberOfDays, int slotsPerDay, List<LocalTime> slotStartTimes) {
        if (numberOfDays <= 0 || slotsPerDay <= 0) {
            throw new IllegalArgumentException("The number of days and slots per day must be greater than zero.");
        }
        if (slotStartTimes.size() != slotsPerDay) {
            throw new IllegalArgumentException("A start time must be given for each slot of the day.");
        }
        this.numberOfDays = numberOfDays;
        this.slotsPerDay = slotsPerDay;
        this.slotStartTimes = new ArrayList<>(slotStartTimes);
    }

    public int getNumberOfDays() {
        return numberOfDays;
    }

    public int getSlotsPerDay() {
        return slotsPerDay;
    }

    public List<LocalTime> getSlotStartTimes() {
        return Collections.unmodifiableList(slotStartTimes);
    }

    public List<TimeSlot> generateTimeSlots() {
        List<TimeSlot> slots = new ArrayList<>();
        for (int day = 1; day <= numberOfDays; day++) {
            for (int slot = 1; slot <= slotsPerDay; slot++) {
                slots.add(new TimeSlot(day, slot, slotStartTimes.get(slot - 1)));
            }
        }
        return slots;
    }
}
