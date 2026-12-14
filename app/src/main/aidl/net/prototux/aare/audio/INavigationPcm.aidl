package net.prototux.aare.audio;

/** Local, phone-only bridge used by the patched Waze to hand its guidance PCM to AARE. */
interface INavigationPcm {
    /** Format of the PCM bytes that follow. [token] must match the one compiled into Waze. */
    void start(String token, int sampleRate, int channelCount);

    /** 16-bit PCM, little endian, interleaved, in the format given to [start]. */
    void feed(in byte[] pcm);

    /** Guidance prompt finished; the car channel stays open and silent for the next one. */
    void promptDone();
}
