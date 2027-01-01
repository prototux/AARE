package net.prototux.aare.transport.wireless;

/** The Wi-Fi helper Shizuku runs with adb (shell) rights (ShellWifiService). */
interface IShellWifi {
    /** What scanFor returns for a network that isn't in reach, and when there was no scan to look at. */
    const int NOT_HEARD = 1;
    const int NO_SCAN = 2;

    /**
     * Whether Android approves AARE's own Wi-Fi network requests without its "connect to device"
     * dialog. Returns null when done, else what went wrong.
     */
    String setNetworkRequestsApproved(boolean approved) = 1;

    /**
     * Scans once and returns how strong that one network is, in dBm (always below 0), NOT_HEARD or
     * NO_SCAN. Nothing else a scan finds leaves the helper. bssid: null when the name has to do.
     */
    int scanFor(String ssid, String bssid) = 2;

    /** Shizuku's user-service teardown call. */
    void destroy() = 16777114;
}
