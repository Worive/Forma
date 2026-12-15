package com.worive.forma.server;

import net.minecraft.world.GameRules;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.WorldInfo;

import com.worive.forma.common.api.WorldControlBackend.Change;
import com.worive.forma.common.api.WorldControlBackend.Operation;
import com.worive.forma.common.api.WorldProperties;
import com.worive.forma.common.api.WorldProperties.Weather;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Overworld settings, read and written on the server thread. */
public final class WorldEnvironment {

    private static final String STOP_WEATHER = "formaStopWeather";
    private static final String DISABLE_ENVIRONMENT = "formaDisableEnvironment";
    private static final String RESUME_DAYLIGHT = "formaResumeDaylight";
    private static final String RESUME_WEATHER = "formaResumeWeather";
    private static final String DAYLIGHT = "doDaylightCycle";
    private static final String GRAVITY = "formaBlockGravity";
    private static final String FLOW = "formaLiquidFlow";
    private static final String FIRE = "doFireTick";
    private static final String RANDOM_TICKS = "randomTickSpeed";
    private static final int WEATHER_DURATION = 12000;
    // Set while WorldBlocks writes, so blocks Forma places stay put. Only the server thread touches it.
    private static WorldServer writing;
    private static boolean replaying;

    public static WorldProperties apply(WorldServer world, Change change) {
        if (world.provider.dimensionId != 0) return null;
        if (change.time() < -1 || change.time() >= WorldProperties.TICKS_PER_DAY) {
            throw new IllegalArgumentException("Invalid world time");
        }
        int value = change.value();
        if (change.operation() == Operation.SET_WEATHER && (value < 0 || value >= Weather.values().length))
            throw new IllegalArgumentException("Invalid weather");
        if (change.operation() == Operation.RANDOM_TICKS && (value < 0 || value > WorldProperties.MAX_RANDOM_TICKS))
            throw new IllegalArgumentException("Invalid tick speed");
        if (change.time() >= 0) setTime(world, change.time());
        switch (change.operation()) {
            case READ -> {}
            case DAYLIGHT -> toggleDaylight(world);
            case SET_WEATHER -> setWeather(world, Weather.values()[value]);
            case WEATHER -> toggleWeather(world);
            case ENVIRONMENT -> toggleEnvironment(world);
            case GRAVITY -> toggleGravity(world);
            case FLOW -> toggleFlow(world);
            case FIRE -> toggleFire(world);
            case RANDOM_TICKS -> setRandomTickSpeed(world, value);
        }
        return read(world);
    }

    public static WorldProperties read(WorldServer world) {
        return new WorldProperties(
            (int) Math.floorMod(world.getWorldTime(), WorldProperties.TICKS_PER_DAY),
            !world.getGameRules()
                .getGameRuleBooleanValue(DAYLIGHT),
            weather(world.getWorldInfo()),
            stopped(world),
            environmentDisabled(world),
            !gravity(world),
            !flows(world),
            !enabled(world.getGameRules(), FIRE),
            randomTickSpeed(world));
    }

    public static boolean removingOwnerlessMachine(Object tile) {
        if (writing == null || !(tile instanceof net.minecraft.tileentity.TileEntity entity)
            || entity.getWorldObj() != writing) return false;
        try {
            return tile.getClass()
                .getMethod("getOwnerUuid")
                .invoke(tile) == null;
        } catch (ReflectiveOperationException | LinkageError incompatible) {
            return false;
        }
    }

    static void writing(WorldServer world, boolean replay) {
        writing = world;
        replaying = replay;
    }

    /** A history snapshot already contains its exact orientation, even if neighbors are still missing. */
    public static boolean replaying(World world) {
        return replaying && writing == world;
    }

    /** Whether a block added to this world was written by a Forma edit and should not fall, flow, or mix. */
    public static boolean writing(World world) {
        return writing == world;
    }

    /** Whether sand and gravel fall. Gamerules are shared by all dimensions. */
    public static boolean gravity(World world) {
        return enabled(world.getGameRules(), GRAVITY);
    }

    /** Whether water, lava, and Forge fluids spread. */
    public static boolean flows(World world) {
        return enabled(world.getGameRules(), FLOW);
    }

    public static void toggleGravity(WorldServer world) {
        toggle(world.getGameRules(), GRAVITY);
    }

    public static void toggleFlow(WorldServer world) {
        toggle(world.getGameRules(), FLOW);
    }

    public static void toggleFire(WorldServer world) {
        toggle(world.getGameRules(), FIRE);
    }

    /** Preserves the vanilla rate in older worlds and bounds values set by command or imported saves. */
    public static int randomTickSpeed(World world) {
        String saved = world.getGameRules()
            .getGameRuleStringValue(RANDOM_TICKS);
        if (saved.isEmpty()) return WorldProperties.DEFAULT_RANDOM_TICKS;
        try {
            return Math.max(0, Math.min(WorldProperties.MAX_RANDOM_TICKS, Integer.parseInt(saved)));
        } catch (NumberFormatException ignored) {
            return WorldProperties.DEFAULT_RANDOM_TICKS;
        }
    }

    public static void setRandomTickSpeed(WorldServer world, int attempts) {
        if (attempts < 0 || attempts > WorldProperties.MAX_RANDOM_TICKS) {
            throw new IllegalArgumentException("Random tick speed must be 0–" + WorldProperties.MAX_RANDOM_TICKS);
        }
        world.getGameRules()
            .setOrCreateGameRule(RANDOM_TICKS, Integer.toString(attempts));
    }

    private static boolean enabled(GameRules rules, String rule) {
        return !rules.hasRule(rule) || rules.getGameRuleBooleanValue(rule);
    }

    private static void toggle(GameRules rules, String rule) {
        rules.setOrCreateGameRule(rule, Boolean.toString(!enabled(rules, rule)));
    }

    public static void setTime(WorldServer world, int ticks) {
        if (ticks < 0 || ticks >= WorldProperties.TICKS_PER_DAY) {
            throw new IllegalArgumentException("Time must be between 0 and 23999");
        }
        if (environmentDisabled(world)) return;
        long startOfDay = world.getWorldTime() - Math.floorMod(world.getWorldTime(), WorldProperties.TICKS_PER_DAY);
        world.setWorldTime(startOfDay + ticks);
    }

    public static void toggleDaylight(WorldServer world) {
        if (environmentDisabled(world)) return;
        boolean running = world.getGameRules()
            .getGameRuleBooleanValue(DAYLIGHT);
        world.getGameRules()
            .setOrCreateGameRule(DAYLIGHT, Boolean.toString(!running));
    }

    public static void setWeather(WorldServer world, Weather weather) {
        if (stopped(world)) return;
        WorldInfo info = world.getWorldInfo();
        info.setRaining(weather != Weather.CLEAR);
        info.setThundering(weather == Weather.STORM);
        info.setRainTime(WEATHER_DURATION);
        info.setThunderTime(weather == Weather.STORM ? WEATHER_DURATION : WEATHER_DURATION * 2);
    }

    public static void toggleWeather(WorldServer world) {
        if (environmentDisabled(world)) return;
        boolean stop = !stopped(world);
        world.getGameRules()
            .setOrCreateGameRule(STOP_WEATHER, Boolean.toString(stop));
        WorldInfo info = world.getWorldInfo();
        if (stop) {
            clearWeather(info);
        } else {
            info.setRainTime(0);
            info.setThunderTime(0);
        }
    }

    private static boolean stopped(WorldServer world) {
        return environmentDisabled(world) || world.getGameRules()
            .getGameRuleBooleanValue(STOP_WEATHER);
    }

    private static boolean environmentDisabled(WorldServer world) {
        return world.getGameRules()
            .getGameRuleBooleanValue(DISABLE_ENVIRONMENT);
    }

    private static Weather weather(WorldInfo info) {
        return info.isRaining() ? (info.isThundering() ? Weather.STORM : Weather.RAIN) : Weather.CLEAR;
    }

    public static void toggleEnvironment(WorldServer world) {
        GameRules rules = world.getGameRules();
        if (environmentDisabled(world)) {
            boolean resumeDaylight = !rules.hasRule(RESUME_DAYLIGHT) || rules.getGameRuleBooleanValue(RESUME_DAYLIGHT);
            rules.setOrCreateGameRule(DAYLIGHT, Boolean.toString(resumeDaylight));
            rules.setOrCreateGameRule(DISABLE_ENVIRONMENT, "false");
            String saved = rules.getGameRuleStringValue(RESUME_WEATHER);
            Weather resumeWeather = "STORM".equals(saved) ? Weather.STORM
                : "RAIN".equals(saved) ? Weather.RAIN : Weather.CLEAR;
            setWeather(world, resumeWeather);
        } else {
            rules.setOrCreateGameRule(RESUME_DAYLIGHT, Boolean.toString(rules.getGameRuleBooleanValue(DAYLIGHT)));
            rules.setOrCreateGameRule(RESUME_WEATHER, weather(world.getWorldInfo()).name());
            rules.setOrCreateGameRule(DAYLIGHT, "false");
            rules.setOrCreateGameRule(DISABLE_ENVIRONMENT, "true");
            clearWeather(world.getWorldInfo());
        }
    }

    @SubscribeEvent
    public void beforeWorldTick(TickEvent.WorldTickEvent event) {
        if (event.phase == TickEvent.Phase.START && event.world instanceof WorldServer world
            && world.provider.dimensionId == 0
            && stopped(world)) {
            clearWeather(world.getWorldInfo());
        }
    }

    private static void clearWeather(WorldInfo info) {
        if (info.isRaining() || info.isThundering() || info.getRainTime() <= 1 || info.getThunderTime() <= 1) {
            info.setRaining(false);
            info.setThundering(false);
            // Vanilla toggles each flag when its positive countdown reaches zero.
            info.setRainTime(WEATHER_DURATION);
            info.setThunderTime(WEATHER_DURATION);
        }
    }
}
