package com.worive.forma.client.integrated;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import net.minecraft.world.biome.BiomeGenBase;

import com.worive.forma.common.api.BuildBackend;
import com.worive.forma.common.api.BuildRequest;
import com.worive.forma.common.api.BuildResult;
import com.worive.forma.common.api.BuildTimeline;
import com.worive.forma.server.BlockEdits;
import com.worive.forma.server.EditJob;

/** Runs Forma's native block edits through the private integrated server. */
public final class IntegratedBuildBackend implements BuildBackend {

    private final IntegratedWorldSession session;
    private final BlockEdits edits;
    private volatile Progress progress;
    private BuildTimeline timeline = BuildTimeline.EMPTY;

    public IntegratedBuildBackend(IntegratedWorldSession session, java.util.UUID owner) {
        edits = new BlockEdits(owner.toString());
        this.session = session;
    }

    @Override
    public String unavailable() {
        return session.available() ? "" : "Build edits require private Creative singleplayer";
    }

    @Override
    public boolean busy() {
        return session.busy();
    }

    @Override
    public List<Biome> biomes() {
        List<Biome> biomes = new ArrayList<>();
        for (BiomeGenBase biome : BiomeGenBase.getBiomeGenArray()) {
            if (biome != null) biomes.add(new Biome(biome.biomeID, biome.biomeName));
        }
        return biomes;
    }

    @Override
    public Progress progress() {
        return progress;
    }

    @Override
    public boolean canStop() {
        return session.canStopTicks();
    }

    @Override
    public boolean stop() {
        return session.stopTicks();
    }

    @Override
    public boolean submit(BuildRequest request, Consumer<BuildResult> complete, Runnable failed) {
        EditJob[] running = new EditJob[1];
        BuildTimeline before = timeline;
        return session.submitTicks(world -> {
            if (running[0] == null) running[0] = edits.start(world, request);
            BuildResult result = running[0].tick(world);
            progress = running[0].progress();
            return result;
        },
            () -> running[0] == null
                ? new BuildResult("Edit stopped before applying", before, null, false, BuildResult.Outcome.STOPPED)
                : running[0].stop(),
            result -> {
                timeline = result.timeline();
                progress = null;
                complete.accept(result);
            },
            () -> {
                progress = null;
                failed.run();
            });
    }
}
