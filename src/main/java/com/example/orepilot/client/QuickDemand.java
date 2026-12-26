package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.Map;

final class QuickDemand {
    static void collect(String text) {
        try {
            String[] args = text.trim().split("\\s+");
            var key =
                    Targets.id(args[0])
                            .filter(ForgeRegistries.ITEMS::containsKey)
                            .orElseThrow(() -> TaskFailure.pause("field_item"));
            int n = args.length > 1 ? Integer.parseInt(args[1]) : 1;
            if (n <= 0
                    || n > 65536
                    || args.length > 3
                    || args.length == 3 && !args[2].equals("plot"))
                throw new NumberFormatException();
            var mc = Minecraft.getInstance();
            var inventory = RecipeCatalog.inventory(mc);
            var result =
                    new MaterialPlanner(new RecipeCatalog(mc, inventory))
                            .plan(Map.of(key.toString(), n), inventory);
            DemandInput.warnMachines(result);
            if (!result.manual().isEmpty())
                ProfileActions.notifyPlayer(
                        Component.translatable(
                                "message.orepilot.manual", result.manual().toString()));
            if (result.gather().isEmpty()) {
                if (result.manual().isEmpty())
                    ProfileActions.notifyPlayer(Component.translatable("message.orepilot.covered"));
                return;
            }
            var order = new MaterialOrder(result);
            if (args.length == 3) {
                if (!result.gather().containsKey("minecraft:moss_block"))
                    throw TaskFailure.pause("moss_aim");
                var home =
                        PositionCodec.decode(
                                        AutomationController.INSTANCE.currentProfile().homePosition)
                                .map(WorldPosition::blockPos)
                                .orElse(null);
                order.mossPlot = MossPlot.mark(mc, home);
            }
            AutomationController.INSTANCE.gather(order);
        } catch (TaskFailure e) {
            ProfileActions.notifyPlayer(e.reason);
        } catch (NumberFormatException e) {
            ProfileActions.notifyPlayer(Component.translatable("demand.orepilot.bad_count"));
        } catch (MaterialPlanner.Limit e) {
            ProfileActions.notifyPlayer(Component.translatable("demand.orepilot.limit"));
        }
    }

    static void list(String text) {
        try {
            var mc = Minecraft.getInstance();
            var goals = DemandInput.parse(text, DemandInput.names());
            var result = DemandInput.calculate(mc, goals, null);
            DemandInput.warnMachines(result);
            if (!result.manual().isEmpty())
                ProfileActions.notifyPlayer(
                        Component.translatable(
                                "message.orepilot.manual", result.manual().toString()));
            if (result.gather().isEmpty()) {
                if (result.manual().isEmpty())
                    ProfileActions.notifyPlayer(Component.translatable("message.orepilot.covered"));
            } else
                AutomationController.INSTANCE.gather(DemandInput.prepare(mc, result, null, null));
        } catch (DemandText.Invalid ex) {
            ProfileActions.notifyPlayer(
                    Component.translatable("demand.orepilot.invalid", ex.entry));
        } catch (MaterialPlanner.Limit e) {
            ProfileActions.notifyPlayer(Component.translatable("demand.orepilot.limit"));
        } catch (TaskFailure e) {
            ProfileActions.notifyPlayer(e.reason);
        }
    }

    private QuickDemand() {}
}
