package com.assistente.empresarial.dto;

public class GoogleCalendarItemDTO {

    private String id;
    private String summary;
    private boolean primary;
    private String accessRole;
    private String backgroundColor;
    private String timeZone;

    public GoogleCalendarItemDTO() {
    }

    public GoogleCalendarItemDTO(String id, String summary, boolean primary, String accessRole, String backgroundColor, String timeZone) {
        this.id = id;
        this.summary = summary;
        this.primary = primary;
        this.accessRole = accessRole;
        this.backgroundColor = backgroundColor;
        this.timeZone = timeZone;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getSummary() {
        return summary;
    }

    public void setSummary(String summary) {
        this.summary = summary;
    }

    public boolean isPrimary() {
        return primary;
    }

    public void setPrimary(boolean primary) {
        this.primary = primary;
    }

    public String getAccessRole() {
        return accessRole;
    }

    public void setAccessRole(String accessRole) {
        this.accessRole = accessRole;
    }

    public String getBackgroundColor() {
        return backgroundColor;
    }

    public void setBackgroundColor(String backgroundColor) {
        this.backgroundColor = backgroundColor;
    }

    public String getTimeZone() {
        return timeZone;
    }

    public void setTimeZone(String timeZone) {
        this.timeZone = timeZone;
    }
}
