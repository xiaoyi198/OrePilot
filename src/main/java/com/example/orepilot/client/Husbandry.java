package com.example.orepilot.client;

import static com.example.orepilot.client.OreSurvey.*;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.animal.*;
import net.minecraft.world.entity.animal.goat.Goat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

import java.util.*;

/**
 * Pairs compatible adults before spending feed. Tracks successful feed actions, never assumes a
 * birth.
 */
final class Husbandry {
    private final FieldActions a;
    private final FieldTask job;
    private int next, aimSince;
    private UUID pending;
    private Item feed;
    private int before;

    Husbandry(FieldActions actions, FieldTask task) {
        a = actions;
        job = task;
    }

    private boolean candidate(Animal animal) {
        if (animal.isBaby()
                || !animal.isAlive()
                || animal.hasCustomName()
                || animal.isPassenger()
                || job.fed.contains(animal.getUUID())
                || !job.spec.within(point(animal.blockPosition()))) return false;
        return animal instanceof Cow
                || animal instanceof Pig
                || animal instanceof Chicken
                || animal instanceof Goat
                || animal instanceof Rabbit
                || animal instanceof Sheep;
    }

    private List<Animal> animals() {
        var box = new AABB(pos(job.spec.origin())).inflate(job.spec.size(), 4, job.spec.size());
        var list = a.mc.level.getEntitiesOfClass(Animal.class, box, this::candidate);
        list.sort(Comparator.comparingDouble(animal -> animal.distanceToSqr(a.mc.player)));
        return list;
    }

    private boolean matches(Animal animal, ItemStack stack) {
        return RecipeCatalog.basic(stack)
                && animal.isFood(stack)
                && (job.spec.item() == null
                        || job.spec.item().isBlank()
                        || job.spec.item().equals(RecipeCatalog.id(stack)));
    }

    private Item choose(Animal animal, int amount) {
        var p = a.mc.player;
        for (var stack : p.getInventory().items) {
            if (matches(animal, stack) && InventoryManager.countItem(p, stack.getItem()) >= amount)
                return stack.getItem();
        }
        return null;
    }

    private boolean pair(List<Animal> animals) {
        for (Animal first : animals) {
            for (Animal second : animals) {
                if (first == second
                        || first.getType() != second.getType()
                        || first.distanceToSqr(second) > 49) continue;
                Item ingredient = choose(first, 2);
                if (ingredient == null) continue;
                feed = ingredient;
                job.first = first.getUUID();
                job.second = second.getUUID();
                return true;
            }
        }
        return false;
    }

    boolean tick() {
        var p = a.mc.player;
        if (a.travel.clock < next) return false;
        if (pending != null) {
            if (InventoryManager.countItem(p, feed) < before) {
                job.fed.add(pending);
                job.changed++;
                if (pending.equals(job.first)) job.first = null;
                else {
                    job.second = null;
                    job.progress++;
                }
            } else {
                job.fed.add(pending);
                job.first = job.second = null;
            }
            pending = null;
            aimSince = 0;
            a.done();
        }
        if (job.progress >= job.limit()) return true;
        if (p.blockPosition().distSqr(pos(job.spec.origin())) > Math.pow(job.spec.size() + 3, 2)) {
            a.travel.walk(p, pos(job.spec.origin()), 3);
            return false;
        }
        var animals = animals();
        if (job.first == null && job.second == null && !pair(animals)) {
            if (job.progress == 0) throw TaskFailure.pause("animals");
            return true;
        }
        UUID id = job.first != null ? job.first : job.second;
        var animal = animals.stream().filter(m -> m.getUUID().equals(id)).findFirst().orElse(null);
        if (animal == null) {
            job.first = job.second = null;
            aimSince = 0;
            return false;
        }
        if (feed == null || !animal.isFood(new ItemStack(feed))) feed = choose(animal, 1);
        if (feed == null) throw TaskFailure.pause("animals");
        if (aimSince == 0) aimSince = a.travel.clock;
        if (a.travel.clock - aimSince > 220) {
            job.fed.add(id);
            job.first = job.second = null;
            aimSince = 0;
            a.reset();
            return false;
        }
        if (p.distanceToSqr(animal) > 6.25 || !p.canReach(animal, 0) || !p.hasLineOfSight(animal)) {
            a.travel.walk(p, animal.blockPosition(), 1);
            return false;
        }
        a.travel.stop();
        if (!InventoryManager.select(a.mc, s -> s.is(feed) && RecipeCatalog.basic(s))) return false;
        Hands.aim(p, animal.getBoundingBox().getCenter());
        if (a.mc.crosshairPickEntity != animal) return false;
        before = InventoryManager.countItem(p, feed);
        var result = a.mc.gameMode.interact(p, animal, InteractionHand.MAIN_HAND);
        if (result.shouldSwing()) p.swing(InteractionHand.MAIN_HAND);
        pending = animal.getUUID();
        next = a.travel.clock + 12;
        return false;
    }
}
