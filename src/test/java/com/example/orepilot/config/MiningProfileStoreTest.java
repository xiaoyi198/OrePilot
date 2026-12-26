package com.example.orepilot.config;

import static org.junit.Assert.*;

import org.junit.*;
import org.junit.rules.TemporaryFolder;

import java.nio.file.*;

public class MiningProfileStoreTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private Path dir;
    private static final String DIM = "minecraft:overworld";
    private static final String OLD =
            """
{"profiles":{"legacy":{"dimension":"minecraft:overworld","name":"iron",
"oreTargets":["#forge:ores/iron"],"homePosition":"minecraft:overworld@5,64,5",
"minimumFoodCount":999,"customSupplyItems":null}},"active":{"minecraft:overworld":"iron"}}
""";

    @Before
    public void setUp() throws Exception {
        dir = folder.getRoot().toPath();
        Files.writeString(dir.resolve(MiningProfileStore.FILE_NAME), OLD);
        MiningProfileStore.bind(dir, "a");
    }

    @After
    public void end() {
        MiningProfileStore.clear();
    }

    @Test
    public void legacyTargetsSurviveButNotCoordinates() throws Exception {
        var p = MiningProfileStore.get(DIM);
        assertEquals("iron", p.name);
        assertTrue(p.homePosition.isEmpty());
        assertEquals(256, p.minimumFoodCount);
        assertTrue(p.customSupplyItems.isEmpty());
        assertEquals("#forge:ores/iron", p.oreTargets.get(0));
        MiningProfileStore.save();
        assertEquals(OLD, Files.readString(dir.resolve(MiningProfileStore.FILE_NAME)));
    }

    @Test
    public void twoWorldsHaveIndependentStations() {
        MiningProfileStore.get(DIM).homePosition = "minecraft:overworld@8,8,8";
        MiningProfileStore.save();
        MiningProfileStore.bind(dir, "b");
        assertTrue(MiningProfileStore.get(DIM).homePosition.isEmpty());
        MiningProfileStore.bind(dir, "a");
        assertEquals("minecraft:overworld@8,8,8", MiningProfileStore.get(DIM).homePosition);
    }

    @Test
    public void copyIsIndependentAndLastProfileCannotBeDeleted() {
        assertTrue(MiningProfileStore.create(DIM, "new name"));
        MiningProfileStore.get(DIM).oreTargets.clear();
        assertTrue(MiningProfileStore.activate(DIM, "iron"));
        assertEquals(1, MiningProfileStore.get(DIM).oreTargets.size());
        assertTrue(MiningProfileStore.delete(DIM, "new_name"));
        assertFalse(MiningProfileStore.delete(DIM, "iron"));
    }

    @Test
    public void invalidInputCannotBeOverwritten() throws Exception {
        MiningProfileStore.get(DIM);
        MiningProfileStore.save();
        Path file;
        try (var paths = Files.list(dir.resolve("orepilot"))) {
            file = paths.findFirst().orElseThrow();
        }
        Files.writeString(file, "bad json");
        MiningProfileStore.clear();
        MiningProfileStore.bind(dir, "a");
        MiningProfileStore.save();
        assertFalse(MiningProfileStore.failure().isEmpty());
        assertEquals("bad json", Files.readString(file));
    }
}
