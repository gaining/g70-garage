package com.g70.obd;

/** Where readings come from: the car, or the simulator used for testing. */
interface Source {
    /** Fills in the readings. slow is true every few seconds, for things that hardly change. */
    void read(Live l, boolean slow) throws Exception;
}
