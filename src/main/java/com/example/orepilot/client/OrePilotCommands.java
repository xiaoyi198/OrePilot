package com.example.orepilot.client;

import static com.example.orepilot.client.CommandHints.*;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.example.orepilot.config.CombatStrategy;
import com.example.orepilot.config.ExecutionPolicy;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;

import java.util.List;
import java.util.function.*;

public final class OrePilotCommands {
    public static void register(RegisterClientCommandsEvent event) {
        var c = AutomationController.INSTANCE;
        Runnable desk = () -> Minecraft.getInstance().setScreen(new OrePilotDashboardScreen(null));
        var root = action("orepilot", desk);
        root.then(action("gui", desk));
        root.then(action("check", c::check));
        root.then(action("toggle", c::toggle));
        root.then(action("start", c::start));
        root.then(action("pause", c::pause));
        root.then(action("resume", c::resume));
        root.then(action("stop", c::stop));
        root.then(action("status", c::showStatus));
        root.then(action("home", c::home));
        root.then(action("deposit", c::deposit));
        root.then(action("stock", c::stock));
        root.then(action("sethome", c::setHome));
        root.then(action("setchest", c::setChest));
        root.then(action("setcrafting", c::setCrafting));
        root.then(action("setfurnace", c::setFurnace));
        root.then(action("clearfurnace", c::clearFurnace));
        root.then(action("setsupply", c::setSupply));
        root.then(action("clearsupply", c::clearSupply));
        root.then(action("reload", c::reloadConfig));
        root.then(number("food", "count", 0, 256, c::setFood));
        root.then(number("timer", "minutes", 0, 1440, c::setDuration));

        root.then(
                action("depot", () -> DepotScreen.open(null, false))
                        .then(action("rules", DepotScreen::rules))
                        .then(action("items", () -> DepotScreen.open(null, true)))
                        .then(text("operation", DEPOT, DepotActions::execute)));
        root.then(
                action("queue", () -> Minecraft.getInstance().setScreen(new QueueScreen(null)))
                        .then(action("start", c::startQueue))
                        .then(literal("add").then(text("job", JOB, QueueActions::add)))
                        .then(
                                number(
                                        "remove",
                                        "number",
                                        1,
                                        JobQueue.LIMIT,
                                        i -> QueueActions.remove(i - 1))));
        root.then(
                action("work", () -> Minecraft.getInstance().setScreen(new FieldScreen(null)))
                        .then(text("task", WORK, FieldSetup::execute)));
        root.then(literal("collect").then(text("item", ITEM, QuickDemand::collect)));
        root.then(literal("list").then(text("items", LIST, QuickDemand::list)));
        root.then(
                action("reports", () -> Minecraft.getInstance().setScreen(new ReportScreen(null)))
                        .then(
                                action(
                                        "export",
                                        () -> ProfileActions.notifyPlayer(ReportScreen.export()))));
        root.then(action("catalog", CatalogExporter::start));
        root.then(
                action("demand", () -> Minecraft.getInstance().setScreen(new DemandScreen(null))));

        var presets = literal("preset");
        for (var name : List.of("all", "iron", "diamond", "logs", "look"))
            presets.then(action(name, () -> c.preset(name)));
        root.then(presets);
        root.then(
                literal("ores")
                        .then(action("list", c::listOres))
                        .then(literal("add").then(text("block", BLOCK, c::addOre)))
                        .then(literal("remove").then(text("block", TARGET, c::removeOre))));
        root.then(
                literal("profile")
                        .then(action("list", c::listProfiles))
                        .then(literal("create").then(text("name", NONE, c::createProfile)))
                        .then(literal("select").then(text("name", PROFILE, c::activateProfile)))
                        .then(literal("delete").then(text("name", PROFILE, c::deleteProfile))));
        root.then(
                literal("height")
                        .then(
                                argument("min", IntegerArgumentType.integer(-64, 320))
                                        .then(
                                                argument(
                                                                "max",
                                                                IntegerArgumentType.integer(
                                                                        -64, 320))
                                                        .executes(
                                                                ctx -> {
                                                                    c.setMiningHeight(
                                                                            IntegerArgumentType
                                                                                    .getInteger(
                                                                                            ctx,
                                                                                            "min"),
                                                                            IntegerArgumentType
                                                                                    .getInteger(
                                                                                            ctx,
                                                                                            "max"));
                                                                    return 1;
                                                                }))));
        root.then(
                literal("threshold")
                        .then(decimal("inventory", "ratio", 0.10, 1.0, c::setInventoryThreshold))
                        .then(decimal("health", "points", 1.0, 20.0, c::setMinimumHealth)));
        root.then(
                literal("strategy")
                        .then(action("combat", () -> c.setCombatStrategy(CombatStrategy.COMBAT)))
                        .then(action("retreat", () -> c.setCombatStrategy(CombatStrategy.RETREAT)))
                        .then(action("ignore", () -> c.setCombatStrategy(CombatStrategy.IGNORE))));
        root.then(
                literal("policy")
                        .then(
                                action(
                                        "ask",
                                        () -> c.setExecutionPolicy(ExecutionPolicy.ASK_ON_JOIN)))
                        .then(
                                action(
                                        "allowlist",
                                        () -> c.setExecutionPolicy(ExecutionPolicy.ALLOWLIST)))
                        .then(
                                action(
                                        "singleplayer",
                                        () ->
                                                c.setExecutionPolicy(
                                                        ExecutionPolicy.SINGLEPLAYER_ONLY)))
                        .then(
                                action(
                                        "any-server",
                                        () -> c.setExecutionPolicy(ExecutionPolicy.ANY_SERVER))));
        event.getDispatcher().register(root);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> action(String name, Runnable task) {
        return literal(name)
                .executes(
                        ctx -> {
                            task.run();
                            return 1;
                        });
    }

    private static LiteralArgumentBuilder<CommandSourceStack> number(
            String name, String arg, int min, int max, IntConsumer task) {
        return literal(name)
                .then(
                        argument(arg, IntegerArgumentType.integer(min, max))
                                .executes(
                                        ctx -> {
                                            task.accept(IntegerArgumentType.getInteger(ctx, arg));
                                            return 1;
                                        }));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> decimal(
            String name, String arg, double min, double max, DoubleConsumer task) {
        return literal(name)
                .then(
                        argument(arg, DoubleArgumentType.doubleArg(min, max))
                                .executes(
                                        ctx -> {
                                            task.accept(DoubleArgumentType.getDouble(ctx, arg));
                                            return 1;
                                        }));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> text(
            String arg, CommandHints hint, Consumer<String> task) {
        var value = argument(arg, StringArgumentType.greedyString());
        if (hint != NONE) value.suggests((context, builder) -> hint.complete(builder));
        return value.executes(
                ctx -> {
                    task.accept(StringArgumentType.getString(ctx, arg));
                    return 1;
                });
    }

    private OrePilotCommands() {}
}
