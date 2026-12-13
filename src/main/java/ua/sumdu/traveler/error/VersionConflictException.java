package ua.sumdu.traveler.error;

public class VersionConflictException extends RuntimeException {

    private final int currentVersion;

    public VersionConflictException(String message, int currentVersion) {
        super(message);
        this.currentVersion = currentVersion;
    }

    public int getCurrentVersion() {
        return currentVersion;
    }
}
