package com.trustvault.vault;

/** Numbers for the dashboard cards. */
public record Overview(long owned, long sharedWithMe, long activeGrantsGiven, long eventsThisWeek) {
}
