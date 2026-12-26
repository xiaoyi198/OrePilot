package com.example.orepilot.client;

import com.example.orepilot.OrePilot;

import net.minecraft.network.chat.Component;
import net.minecraftforge.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;

record ReportBook(List<RunReport> jobs) {
    static final int LIMIT = 100;

    ReportBook {
        jobs = List.copyOf(jobs);
    }

    ReportBook() {
        this(List.of());
    }

    ReportBook append(RunReport job) {
        var updated = new ArrayList<RunReport>();
        updated.add(job);
        for (var old : jobs) {
            if (updated.size() >= LIMIT) break;
            if (!old.id().equals(job.id())) updated.add(old);
        }
        return new ReportBook(updated);
    }

    static Path path(String world, String dimension, String profile) {
        return WorldFiles.path("history", world, dimension, profile);
    }

    static ReportBook read(Path file) {
        return WorldFiles.read(file, ReportBook.class, ReportBook::new);
    }

    static void save(Path file, RunReport report) {
        try {
            if (WorldFiles.write(file, read(file).append(report))) return;
        } catch (RuntimeException failure) {
            OrePilot.LOGGER.warn("Report not written", failure);
        }
        ProfileActions.notifyPlayer(
                Component.translatable("error.orepilot.profile_io", file.getFileName().toString()));
    }

    static void row(StringBuilder csv, Object... fields) {
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) csv.append(',');
            var text = String.valueOf(fields[i]).strip();
            if (!text.isEmpty() && "=+-@".indexOf(text.charAt(0)) >= 0) text = "'" + text;
            csv.append('"').append(text.replace("\"", "\"\"")).append('"');
        }
        csv.append("\r\n");
    }

    String csv(boolean chinese) {
        var out = new StringBuilder("\uFEFF");
        String labels =
                chinese
                        ? "任务编号,开始时间,结束时间,任务,状态,说明,用时秒,作业进度,存入件数,入库趟数,补给次数,新增箱子,挥击,射箭,举盾,撤退,死亡,重新寻路,最低生命,入库明细,合成明细,取用明细,仓库开箱次数,核对批次,整理趟数,跨箱转移件数,单趟最多格数,单趟最多件数"
                        : "Job,Start,End,Task,Status,Reason,Seconds,Progress,Stored,Trips,Supply"
                              + " runs,New chests,Swings,Shots,Guards,Retreats,Deaths,Replans,Min"
                              + " health,Deposited,Crafted,Restocked,Warehouse opens,Verified"
                              + " batches,Sort trips,Relocated items,Peak slots,Peak load";
        row(out, (Object[]) labels.split(","));
        for (var job : jobs) {
            row(
                    out,
                    job.id(),
                    timestamp(job.started()),
                    timestamp(job.ended()),
                    job.task(),
                    job.status(),
                    job.reason(),
                    job.seconds(),
                    job.actions(),
                    job.stored(),
                    job.trips(),
                    job.supplies(),
                    job.expansions(),
                    job.swings(),
                    job.shots(),
                    job.guards(),
                    job.retreats(),
                    job.deaths(),
                    job.replans(),
                    job.health(),
                    job.cargo(),
                    job.crafted(),
                    job.restocked(),
                    job.opened(),
                    job.batches(),
                    job.sortTrips(),
                    job.sorted(),
                    job.peakSlots(),
                    job.peakItems());
        }
        return out.toString();
    }

    private static String timestamp(long epoch) {
        return Instant.ofEpochMilli(epoch)
                .atZone(ZoneId.systemDefault())
                .format(DateTimeFormatter.ISO_OFFSET_DATE_TIME);
    }

    Path export(boolean chinese) {
        try {
            var folder = FMLPaths.CONFIGDIR.get().resolve("orepilot/reports");
            Files.createDirectories(folder);
            var file =
                    folder.resolve(
                            "runs-"
                                    + LocalDateTime.now()
                                            .format(
                                                    DateTimeFormatter.ofPattern(
                                                            "yyyyMMdd-HHmmss-SSS"))
                                    + ".csv");
            return Files.writeString(file, csv(chinese), StandardOpenOption.CREATE_NEW);
        } catch (IOException failure) {
            OrePilot.LOGGER.warn("Could not write run report", failure);
            throw TaskFailure.pause("profile_io", "runs.csv");
        }
    }
}
