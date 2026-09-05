package com.example.orepilot.client;

import com.example.orepilot.config.CombatStrategy;
import com.example.orepilot.config.ExecutionPolicy;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;

public final class OrePilotCommands {
    public static void register(RegisterClientCommandsEvent event) {
        AutomationController controller = AutomationController.INSTANCE;
        event.getDispatcher().register(Commands.literal("orepilot")
                .then(Commands.literal("start").executes(context -> run(controller::start)))
                .then(Commands.literal("stop").executes(context -> run(controller::stop)))
                .then(Commands.literal("pause").executes(context -> run(controller::pause)))
                .then(Commands.literal("resume").executes(context -> run(controller::resume)))
                .then(Commands.literal("status").executes(context -> run(controller::showStatus)))
                .then(Commands.literal("gui").executes(context -> run(
                        () -> Minecraft.getInstance().setScreen(new OrePilotDashboardScreen(null))
                )))
                .then(Commands.literal("sethome").executes(context -> run(controller::setHome)))
                .then(Commands.literal("setchest").executes(context -> run(controller::setChest)))
                .then(Commands.literal("setcrafting").executes(context -> run(controller::setCrafting)))
                .then(Commands.literal("reload").executes(context -> run(controller::reloadConfig)))
                .then(Commands.literal("ores")
                        .then(Commands.literal("list").executes(context -> run(controller::listOres)))
                        .then(Commands.literal("add")
                                .then(Commands.argument("block", StringArgumentType.word())
                                        .executes(context -> run(() -> controller.addOre(
                                                StringArgumentType.getString(context, "block")
                                        )))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument("block", StringArgumentType.word())
                                        .executes(context -> run(() -> controller.removeOre(
                                                StringArgumentType.getString(context, "block")
                                        ))))))
                .then(Commands.literal("profile")
                        .then(Commands.literal("list").executes(context -> run(controller::listProfiles)))
                        .then(Commands.literal("create")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(context -> run(() -> controller.createProfile(
                                                StringArgumentType.getString(context, "name")
                                        )))))
                        .then(Commands.literal("select")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(context -> run(() -> controller.activateProfile(
                                                StringArgumentType.getString(context, "name")
                                        )))))
                        .then(Commands.literal("delete")
                                .then(Commands.argument("name", StringArgumentType.word())
                                        .executes(context -> run(() -> controller.deleteProfile(
                                                StringArgumentType.getString(context, "name")
                                        ))))))
                .then(Commands.literal("height")
                        .then(Commands.argument("min", IntegerArgumentType.integer(-64, 320))
                                .then(Commands.argument("max", IntegerArgumentType.integer(-64, 320))
                                        .executes(context -> run(() -> controller.setMiningHeight(
                                                IntegerArgumentType.getInteger(context, "min"),
                                                IntegerArgumentType.getInteger(context, "max")
                                        ))))))
                .then(Commands.literal("threshold")
                        .then(Commands.literal("inventory")
                                .then(Commands.argument("ratio", DoubleArgumentType.doubleArg(0.10D, 1.00D))
                                        .executes(context -> run(() -> controller.setInventoryThreshold(
                                                DoubleArgumentType.getDouble(context, "ratio")
                                        )))))
                        .then(Commands.literal("health")
                                .then(Commands.argument("points", DoubleArgumentType.doubleArg(1.0D, 20.0D))
                                        .executes(context -> run(() -> controller.setMinimumHealth(
                                                DoubleArgumentType.getDouble(context, "points")
                                        ))))))
                .then(Commands.literal("strategy")
                        .then(Commands.literal("combat")
                                .executes(context -> run(() -> controller.setCombatStrategy(CombatStrategy.COMBAT))))
                        .then(Commands.literal("retreat")
                                .executes(context -> run(() -> controller.setCombatStrategy(CombatStrategy.RETREAT))))
                        .then(Commands.literal("ignore")
                                .executes(context -> run(() -> controller.setCombatStrategy(CombatStrategy.IGNORE)))))
                .then(Commands.literal("policy")
                        .then(Commands.literal("singleplayer")
                                .executes(context -> run(() -> controller.setExecutionPolicy(
                                        ExecutionPolicy.SINGLEPLAYER_ONLY
                                ))))
                        .then(Commands.literal("allowlist")
                                .executes(context -> run(() -> controller.setExecutionPolicy(ExecutionPolicy.ALLOWLIST))))
                        .then(Commands.literal("any-server")
                                .executes(context -> run(() -> controller.setExecutionPolicy(ExecutionPolicy.ANY_SERVER))))));
    }

    private static int run(Runnable command) {
        command.run();
        return 1;
    }

    private OrePilotCommands() {
    }
}
