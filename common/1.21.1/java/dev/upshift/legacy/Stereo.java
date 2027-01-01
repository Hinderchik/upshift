package dev.upshift.legacy;

public interface Stereo {
    enum Eye { DESKTOP, LEFT, RIGHT, AUXILIARY }
    Eye eye();
    int scale(int ceiling);
    float currentWeight();
    boolean temporal();
    void finished(Eye eye);
    String value(int index);
    void cycle(int index);
}
