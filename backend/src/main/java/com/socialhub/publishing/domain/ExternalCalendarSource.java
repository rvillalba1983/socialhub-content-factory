package com.socialhub.publishing.domain;

public enum ExternalCalendarSource {
    PUBLORA("Publora"), PUBLER("Publer"), NETWORK("La red");

    private final String label;

    ExternalCalendarSource(String label) { this.label = label; }

    public String label() { return label; }
}
