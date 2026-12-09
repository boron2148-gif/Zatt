package com.classiceditor.app;

/**
 * Render ka dhancha. Step 3 me yahan Media3 Transformer se asli export judega.
 * Abhi sirf batata hai ki kya render hoga.
 */
public class Exporter {

    public static class Config {
        public String name = "vidzok_001";   // output file ka naam (bina .mp4)
        public int height = 1080;            // 2160 (4K), 1440 (2K), 1080, 720, 480
        public int fps = 30;
        public int bitrateMbps = 10;
    }

    public static String describe(ProjectData p) {
        if (p == null) return "Project data nahi mila";
        return p.summary();
    }
}
