package com.example.orepilot.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

public final class BaritoneBridge {
    private Object baritone;
    private Object commandManager;
    private Object pathingBehavior;
    private Method executeMethod;
    private Method isPathingMethod;
    private Method cancelMethod;
    private ClassLoader baritoneClassLoader;
    private BridgeMode mode;

    public synchronized void connect() throws BaritoneException {
        if (baritone != null) {
            return;
        }
        baritoneClassLoader = Thread.currentThread().getContextClassLoader();
        try {
            try {
                connectPublicApi();
            } catch (ClassNotFoundException publicApiMissing) {
                connectStandalone1101();
            }
        } catch (ClassNotFoundException missing) {
            reset();
            throw new BaritoneException("baritone-standalone-forge-1.10.1 is not loaded", missing);
        } catch (NoSuchMethodException | IllegalAccessException incompatible) {
            reset();
            throw new BaritoneException("Loaded Baritone does not expose a supported API or standalone 1.10.1 layout",
                    incompatible);
        } catch (InvocationTargetException initializationFailure) {
            reset();
            throw invocationFailure("Baritone initialization failed", initializationFailure);
        } catch (LinkageError incompatibleBinary) {
            reset();
            throw new BaritoneException("Baritone could not link against this Minecraft/Forge runtime",
                    incompatibleBinary);
        }
    }

    public void mine(List<ResourceLocation> blocks) throws BaritoneException {
        mine(blocks, -64, 320);
    }

    public void mine(List<ResourceLocation> blocks, int minY, int maxY) throws BaritoneException {
        ensureConnected();
        if (blocks.isEmpty()) {
            throw new BaritoneException("No valid mining blocks are configured");
        }
        try {
            executeCommand("set minYLevelWhileMining " + minY);
        } catch (BaritoneException ignored) {
            // Older standalone builds may not expose this setting.
        }
        try {
            executeCommand("set maxYLevelWhileMining " + maxY);
        } catch (BaritoneException ignored) {
            // Older standalone builds may not expose this setting.
        }
        String command = "mine " + blocks.stream().map(ResourceLocation::toString)
                .reduce((left, right) -> left + " " + right).orElseThrow();
        executeCommand(command);
    }

    public void navigateNear(BlockPos position, int radius) throws BaritoneException {
        ensureConnected();
        if (mode == BridgeMode.STANDALONE_1_10_1) {
            BlockPos destination = findStandaloneDestination(position, Math.max(1, radius));
            executeCommand("goto " + destination.getX() + " " + destination.getY() + " " + destination.getZ());
            return;
        }
        try {
            Class<?> goalInterface = Class.forName("baritone.api.pathing.goals.Goal", true, baritoneClassLoader);
            Class<?> goalNearClass = Class.forName("baritone.api.pathing.goals.GoalNear", true, baritoneClassLoader);
            Constructor<?> constructor = goalNearClass.getConstructor(BlockPos.class, int.class);
            Object goal = constructor.newInstance(position, Math.max(1, radius));
            Object process = invoke(baritone.getClass(), baritone, "getCustomGoalProcess", new Class<?>[0]);
            invoke(process.getClass(), process, "setGoalAndPath", new Class<?>[]{goalInterface}, goal);
        } catch (ClassNotFoundException | NoSuchMethodException | InstantiationException
                 | IllegalAccessException incompatible) {
            throw new BaritoneException("Loaded Baritone has an incompatible public goal API", incompatible);
        } catch (InvocationTargetException pathFailure) {
            throw invocationFailure("Baritone could not start navigation", pathFailure);
        }
    }

    public boolean isPathing() throws BaritoneException {
        ensureConnected();
        Object result = invokeBound(isPathingMethod, pathingBehavior, "isPathing");
        if (result instanceof Boolean pathing) {
            return pathing;
        }
        throw new BaritoneException("Baritone returned an invalid pathing state");
    }

    public void cancel() throws BaritoneException {
        if (baritone == null) {
            return;
        }
        invokeBound(cancelMethod, pathingBehavior, "cancelEverything");
    }

    private void connectPublicApi()
            throws ClassNotFoundException, NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        Class<?> apiClass = Class.forName("baritone.api.BaritoneAPI", true, baritoneClassLoader);
        Object provider = invoke(apiClass, null, "getProvider", new Class<?>[0]);
        baritone = invoke(provider.getClass(), provider, "getPrimaryBaritone", new Class<?>[0]);
        if (baritone == null) {
            throw new InvocationTargetException(
                    new IllegalStateException("Baritone returned no primary instance")
            );
        }
        pathingBehavior = invoke(baritone.getClass(), baritone, "getPathingBehavior", new Class<?>[0]);
        commandManager = invoke(baritone.getClass(), baritone, "getCommandManager", new Class<?>[0]);
        cancelMethod = pathingBehavior.getClass().getMethod("cancelEverything");
        isPathingMethod = pathingBehavior.getClass().getMethod("isPathing");
        executeMethod = commandManager.getClass().getMethod("execute", String.class);
        mode = BridgeMode.PUBLIC_API;
    }

    private void connectStandalone1101()
            throws ClassNotFoundException, NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        Class<?> providerEntry = Class.forName("baritone.c", true, baritoneClassLoader);
        String implementationVersion = providerEntry.getPackage().getImplementationVersion();
        if (implementationVersion != null && !"1.10.1".equals(implementationVersion)) {
            throw new NoSuchMethodException("standalone adapter only supports 1.10.1, found " + implementationVersion);
        }

        Method providerGetter = findNoArgMethodReturning(providerEntry, "baritone.api.IBaritoneProvider", true, null);
        Object provider = providerGetter.invoke(null);
        Method primaryGetter = findNoArgMethodReturning(provider.getClass(), "baritone.d", false, null);
        baritone = primaryGetter.invoke(provider);
        if (baritone == null) {
            throw new InvocationTargetException(
                    new IllegalStateException("standalone Baritone returned no primary instance")
            );
        }

        Method pathingGetter = findNoArgMethodReturning(baritone.getClass(), "baritone.g", false, null);
        Method commandGetter = findNoArgMethodReturning(baritone.getClass(), "baritone.av", false, null);
        pathingBehavior = pathingGetter.invoke(baritone);
        commandManager = commandGetter.invoke(baritone);
        executeMethod = findStringBooleanMethod(commandManager.getClass(), "a");
        isPathingMethod = findNoArgMethodReturning(pathingBehavior.getClass(), "boolean", false, "a");
        cancelMethod = findNoArgMethodReturning(pathingBehavior.getClass(), "boolean", false, "c");
        mode = BridgeMode.STANDALONE_1_10_1;
    }

    private void executeCommand(String command) throws BaritoneException {
        Object result = invokeBound(executeMethod, commandManager, "execute", command);
        if (result instanceof Boolean accepted && !accepted) {
            throw new BaritoneException("Baritone rejected command: " + command);
        }
    }

    private Object invokeBound(Method method, Object receiver, String operation, Object... arguments)
            throws BaritoneException {
        try {
            return method.invoke(receiver, arguments);
        } catch (IllegalAccessException inaccessible) {
            throw new BaritoneException("Baritone API method is inaccessible: " + operation, inaccessible);
        } catch (InvocationTargetException callFailure) {
            throw invocationFailure("Baritone API call failed: " + operation, callFailure);
        }
    }

    private void ensureConnected() throws BaritoneException {
        if (baritone == null) {
            connect();
        }
    }

    private static Method findNoArgMethodReturning(Class<?> owner, String returnTypeName, boolean requireStatic,
                                                   String requiredName) throws NoSuchMethodException {
        for (Method method : owner.getMethods()) {
            boolean staticMatches = !requireStatic || Modifier.isStatic(method.getModifiers());
            boolean nameMatches = requiredName == null || requiredName.equals(method.getName());
            if (method.getParameterCount() == 0 && staticMatches && nameMatches
                    && method.getReturnType().getName().equals(returnTypeName)) {
                return method;
            }
        }
        throw new NoSuchMethodException(owner.getName() + " has no no-arg method returning " + returnTypeName);
    }

    private static Method findStringBooleanMethod(Class<?> owner, String requiredName) throws NoSuchMethodException {
        for (Method method : owner.getMethods()) {
            Class<?>[] parameters = method.getParameterTypes();
            if (method.getName().equals(requiredName) && method.getReturnType() == boolean.class
                    && parameters.length == 1 && parameters[0] == String.class) {
                return method;
            }
        }
        throw new NoSuchMethodException(owner.getName() + " has no String -> boolean command method");
    }

    private static Object invoke(Class<?> owner, Object receiver, String method, Class<?>[] parameterTypes,
                                 Object... arguments)
            throws NoSuchMethodException, InvocationTargetException, IllegalAccessException {
        Method reflectedMethod = owner.getMethod(method, parameterTypes);
        return reflectedMethod.invoke(receiver, arguments);
    }

    private static BlockPos findStandaloneDestination(BlockPos target, int radius) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null || minecraft.player == null) {
            return target;
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos candidate : BlockPos.betweenClosed(
                target.offset(-radius, -1, -radius),
                target.offset(radius, 1, radius)
        )) {
            BlockPos immutable = candidate.immutable();
            if (!isStandable(level, immutable)) {
                continue;
            }
            double distance = minecraft.player.distanceToSqr(
                    immutable.getX() + 0.5D, immutable.getY(), immutable.getZ() + 0.5D
            );
            if (distance < bestDistance) {
                best = immutable;
                bestDistance = distance;
            }
        }
        return best == null ? target : best;
    }

    private static boolean isStandable(ClientLevel level, BlockPos feet) {
        BlockState feetState = level.getBlockState(feet);
        BlockState headState = level.getBlockState(feet.above());
        BlockPos floor = feet.below();
        return feetState.getCollisionShape(level, feet).isEmpty()
                && headState.getCollisionShape(level, feet.above()).isEmpty()
                && feetState.getFluidState().isEmpty()
                && level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private void reset() {
        baritone = null;
        commandManager = null;
        pathingBehavior = null;
        executeMethod = null;
        isPathingMethod = null;
        cancelMethod = null;
        mode = null;
    }

    private static BaritoneException invocationFailure(String message, InvocationTargetException failure) {
        Throwable cause = failure.getCause() == null ? failure : failure.getCause();
        return new BaritoneException(message + ": " + cause.getClass().getSimpleName() + ": " + cause.getMessage(),
                cause);
    }

    private enum BridgeMode {
        PUBLIC_API,
        STANDALONE_1_10_1
    }

    public static final class BaritoneException extends Exception {
        public BaritoneException(String message) {
            super(message);
        }

        public BaritoneException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
