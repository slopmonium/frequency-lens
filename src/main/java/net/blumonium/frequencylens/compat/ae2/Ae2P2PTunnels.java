package net.blumonium.frequencylens.compat.ae2;

import appeng.api.parts.IPart;
import appeng.api.parts.IPartHost;
import appeng.api.parts.SelectedPart;
import appeng.parts.p2p.P2PTunnelPart;
import net.blumonium.frequencylens.scan.Candidate;
import net.blumonium.frequencylens.scan.Frequencies;
import net.blumonium.frequencylens.scan.SourceProvider;
import net.blumonium.frequencylens.scan.SourceType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * Applied Energistics 2 P2P tunnels, for the linked-frequency highlight. A tunnel is a part on one face
 * of a cable bus; every tunnel (input and outputs, of any type) with the same frequency is highlighted.
 * Tunnels hold nothing the lens can search for, so they never show up in item or fluid searches.
 *
 * <p>Only loaded when AE2 is installed (see {@code Sources}).
 */
public final class Ae2P2PTunnels implements SourceProvider {

    private Ae2P2PTunnels() {
    }

    public static SourceProvider create() {
        // Touch the classes now, so an AE2 version with a different API fails here and not mid-scan.
        IPartHost.class.getName();
        P2PTunnelPart.class.getName();
        return new Ae2P2PTunnels();
    }

    @Override
    public void collect(BlockEntity blockEntity, Consumer<Candidate> out) {
        if (!(blockEntity instanceof IPartHost host) || blockEntity.isRemoved()) {
            return;
        }
        for (Direction side : Direction.values()) {
            if (host.getPart(side) instanceof P2PTunnelPart<?> tunnel && tunnel.getFrequency() != 0) {
                out.accept(new Candidate(SourceType.P2P_TUNNEL, Frequencies.p2p(tunnel.getFrequency()),
                        blockEntity.getBlockPos().immutable(), side, filter -> false));
            }
        }
    }

    /**
     * Only a click on a P2P tunnel is taken; clicks on cables and other parts go to AE2 as usual. Uses
     * the exact part under the cursor, which works on both sides.
     */
    @Override
    public boolean isLinkable(BlockEntity blockEntity, BlockHitResult hit) {
        return clickedTunnel(blockEntity, hit) != null;
    }

    @Override
    public LinkAttempt link(BlockEntity blockEntity, BlockHitResult hit) {
        P2PTunnelPart<?> tunnel = clickedTunnel(blockEntity, hit);
        if (tunnel == null || tunnel.getFrequency() == 0) {
            return LinkAttempt.failed("message.frequencylens.p2p_no_frequency");
        }
        return LinkAttempt.linked(Frequencies.p2p(tunnel.getFrequency()));
    }

    @Nullable
    private static P2PTunnelPart<?> clickedTunnel(BlockEntity blockEntity, BlockHitResult hit) {
        if (!(blockEntity instanceof IPartHost host) || blockEntity.isRemoved()) {
            return null;
        }
        SelectedPart selected = host.selectPartWorld(hit.getLocation());
        IPart part = selected == null ? null : selected.part;
        return part instanceof P2PTunnelPart<?> tunnel ? tunnel : null;
    }
}
