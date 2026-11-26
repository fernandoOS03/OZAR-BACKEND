package com.zendov.modulos.fotochecks.repositories;

import java.util.UUID;

public interface BadgeParticipantProjection {
    UUID getParticipantId();
    String getGroupName();
    String getHotelName();
    String getRoomNumber();
    String getDynamicAnswers();
}
