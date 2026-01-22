package nico.syncy;

public class SyncyConfig {
    public static final SyncyConfig DEFAULT = new SyncyConfig("", false, -1);
    public String distributorUrl;

    public boolean isDistributor;
    public int servingPort;

    public SyncyConfig(String distributorUrl, boolean isDistributor, int servingPort) {
        this.distributorUrl = distributorUrl;
        this.isDistributor = isDistributor;
        this.servingPort = servingPort;
    }
}
