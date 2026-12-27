package com.smarthis.module.registration;

import com.smarthis.module.billing.*;
import com.smarthis.module.patient.*;
import com.smarthis.module.resource.*;

import jakarta.validation.constraints.Positive;

import java.time.*;
import java.util.*;

public interface RegistrationService {
    record Booking(@Positive long patientId, @Positive long scheduleId) {}

    Registration book(long patientId, long scheduleId);

    Registration cancel(long id);

    List<Registration> mine();

    void authorize(long patientId);
}
