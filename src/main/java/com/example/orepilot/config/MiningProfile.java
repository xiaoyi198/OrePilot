package com.example.orepilot.config;

import java.util.ArrayList;
import java.util.List;

public final class MiningProfile {
    public String dimension;
    public String name = "default";
    public List<String> oreTargets = new ArrayList<>();
    public List<String> oreBlacklist = new ArrayList<>();
    public int minY = -64;
    public int maxY = 320;
    public boolean stopWhenTargetsExhausted;
    public boolean autoResupplyTools = true;
    public boolean autoResupplyFood;
    public int minimumFoodCount = 16;
    public List<String> customSupplyItems = new ArrayList<>();
    public int minimumCustomSupplyCount = 1;
    public String harvestMode = "AUTO";
    public int durationMinutes;
    public String supplyPosition = "";
    public String furnacePosition = "";
    public String homePosition = "";
    public String chestPosition = "";
    public String depotOrigin = "";
    public boolean registeredChest;
    public String craftingPosition = "";

    public MiningProfile() {}

    public MiningProfile(String dimension) {
        this.dimension = dimension;
    }

    public MiningProfile copy(String newName) {
        MiningProfile copy = new MiningProfile(dimension);
        copy.name = newName;
        copy.oreTargets = new ArrayList<>(oreTargets == null ? List.of() : oreTargets);
        copy.oreBlacklist = new ArrayList<>(oreBlacklist == null ? List.of() : oreBlacklist);
        copy.minY = minY;
        copy.maxY = maxY;
        copy.stopWhenTargetsExhausted = stopWhenTargetsExhausted;
        copy.autoResupplyTools = autoResupplyTools;
        copy.autoResupplyFood = autoResupplyFood;
        copy.minimumFoodCount = minimumFoodCount;
        copy.customSupplyItems =
                new ArrayList<>(customSupplyItems == null ? List.of() : customSupplyItems);
        copy.minimumCustomSupplyCount = minimumCustomSupplyCount;
        copy.harvestMode = harvestMode;
        copy.durationMinutes = durationMinutes;
        copy.supplyPosition = supplyPosition;
        copy.furnacePosition = furnacePosition;
        copy.homePosition = homePosition == null ? "" : homePosition;
        copy.depotOrigin = depotOrigin == null ? "" : depotOrigin;
        copy.registeredChest = registeredChest;
        copy.chestPosition = chestPosition == null ? "" : chestPosition;
        copy.craftingPosition = craftingPosition == null ? "" : craftingPosition;
        return copy;
    }
}
