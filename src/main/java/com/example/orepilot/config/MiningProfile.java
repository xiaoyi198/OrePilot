package com.example.orepilot.config;

import java.util.ArrayList;
import java.util.List;

public final class MiningProfile {
    public String dimension;
    public List<String> oreTargets = new ArrayList<>();
    public List<String> oreBlacklist = new ArrayList<>();
    public int minY = -64;
    public int maxY = 320;
    public String homePosition = "";
    public String chestPosition = "";
    public String craftingPosition = "";

    public MiningProfile() {
    }

    public MiningProfile(String dimension) {
        this.dimension = dimension;
    }
}
