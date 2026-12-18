package com.aionn.chat.application.policy;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Set;


public interface ChatAutoReplyPolicy {

    LocalTime workingHourStart();

    LocalTime workingHourEnd();

    Set<DayOfWeek> workingDays();

    ZoneId timezone();
}
