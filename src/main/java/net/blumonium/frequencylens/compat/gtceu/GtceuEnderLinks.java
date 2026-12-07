package net.blumonium.frequencylens.compat.gtceu;

import com.gregtechceu.gtceu.api.blockentity.MetaMachineBlockEntity;
import com.gregtechceu.gtceu.api.blockentity.PipeBlockEntity;
import com.gregtechceu.gtceu.api.capability.ICoverable;
import com.gregtechceu.gtceu.api.capability.forge.GTCapability;
import com.gregtechceu.gtceu.api.cover.CoverBehavior;
import com.gregtechceu.gtceu.api.misc.virtualregistry.VirtualEntry;
import com.gregtechceu.gtceu.api.misc.virtualregistry.entries.VirtualItemStorage;
import com.gregtechceu.gtceu.api.misc.virtualregistry.entries.VirtualTank;
import com.gregtechceu.gtceu.common.cover.ender.AbstractEnderLinkCover;
import com.gregtechceu.gtceu.common.cover.ender.EnderFluidLinkCover;
import com.gregtechceu.gtceu.common.cover.ender.EnderItemLinkCover;
import net.blumonium.frequencylens.scan.Candidate;
import net.blumonium.frequencylens.scan.Frequencies;
import net.blumonium.frequencylens.scan.LensFilter;
import net.blumonium.frequencylens.scan.SourceProvider;
import net.blumonium.frequencylens.scan.SourceType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.items.IItemHandler;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.function.Consumer;

/**
 * GregTech CEu Modern (StarT fork) Ender Item Link and Ender Fluid Link covers. A link's channel is its
 * owner (public, or the placing player for private links) plus its colour; every cover on the same
 * channel shares one virtual item slot or tank in GregTech's {@code VirtualEnderRegistry}.
 *
 * <p>Only loaded when GregTech is installed (see {@code Sources}). Uses the public API, apart from
 * reading a cover's shared entry, which GregTech only exposes to subclasses.
 */
public final class GtceuEnderLinks implements SourceProvider {
    private final Method getEntry;

    private GtceuEnderLinks(Method getEntry) {
        this.getEntry = getEntry;
    }

    public static SourceProvider create() throws ReflectiveOperationException {
        Method method = AbstractEnderLinkCover.class.getDeclaredMethod("getEntry");
        method.setAccessible(true);
        return new GtceuEnderLinks(method);
    }

    @Override
    public void collect(BlockEntity blockEntity, Consumer<Candidate> out) {
        ICoverable coverable = coverable(blockEntity);
        if (coverable == null) {
            return;
        }
        for (CoverBehavior cover : coverable.getCovers()) {
            Candidate candidate = candidate(blockEntity, cover);
            if (candidate != null) {
                out.accept(candidate);
            }
        }
    }

    @Override
    public boolean isLinkable(BlockEntity blockEntity, Direction face) {
        return linkCover(blockEntity, face) != null;
    }

    @Override
    @Nullable
    public String frequencyAt(BlockEntity blockEntity, Direction face) {
        AbstractEnderLinkCover<?> cover = linkCover(blockEntity, face);
        if (cover == null) {
            return null;
        }
        Candidate candidate = candidate(blockEntity, cover);
        return candidate == null ? null : candidate.frequency();
    }

    /** The ender item/fluid link on the clicked face, or else the only one on the block. */
    @Nullable
    private static AbstractEnderLinkCover<?> linkCover(BlockEntity blockEntity, Direction face) {
        ICoverable coverable = coverable(blockEntity);
        if (coverable == null) {
            return null;
        }
        CoverBehavior clicked = coverable.getCoverAtSide(face);
        if (isItemOrFluidLink(clicked)) {
            return (AbstractEnderLinkCover<?>) clicked;
        }
        AbstractEnderLinkCover<?> only = null;
        for (CoverBehavior cover : coverable.getCovers()) {
            if (isItemOrFluidLink(cover)) {
                if (only != null) {
                    return null; // several links and none clicked directly: ambiguous
                }
                only = (AbstractEnderLinkCover<?>) cover;
            }
        }
        return only;
    }

    private static boolean isItemOrFluidLink(@Nullable CoverBehavior cover) {
        return cover instanceof EnderItemLinkCover || cover instanceof EnderFluidLinkCover;
    }

    @Nullable
    private static ICoverable coverable(BlockEntity blockEntity) {
        // Only GregTech's own block entities carry covers; skip the capability lookup for everything else.
        if (!(blockEntity instanceof MetaMachineBlockEntity) && !(blockEntity instanceof PipeBlockEntity<?, ?>)
                || blockEntity.isRemoved()) {
            return null;
        }
        return blockEntity.getCapability(GTCapability.CAPABILITY_COVERABLE).orElse(null);
    }

    @Nullable
    private Candidate candidate(BlockEntity blockEntity, CoverBehavior cover) {
        boolean fluid;
        if (cover instanceof EnderItemLinkCover) {
            fluid = false;
        } else if (cover instanceof EnderFluidLinkCover) {
            fluid = true;
        } else {
            return null;
        }
        AbstractEnderLinkCover<?> link = (AbstractEnderLinkCover<?>) cover;
        VirtualEntry entry = entry(link);
        if (entry == null) {
            return null; // not set up yet (or called on the client, where entries don't exist)
        }
        String frequency = Frequencies.gtLink(fluid, link.getOwner(), entry.getColorStr());
        return new Candidate(fluid ? SourceType.ENDER_FLUID_LINK : SourceType.ENDER_ITEM_LINK, frequency,
                blockEntity.getBlockPos().immutable(), cover.attachedSide, filter -> contains(entry, filter));
    }

    @Nullable
    private VirtualEntry entry(AbstractEnderLinkCover<?> cover) {
        try {
            return (VirtualEntry) getEntry.invoke(cover);
        } catch (ReflectiveOperationException | ClassCastException e) {
            return null;
        }
    }

    private static boolean contains(VirtualEntry entry, LensFilter filter) {
        if (entry instanceof VirtualItemStorage items && filter.kind() == LensFilter.Kind.ITEM) {
            IItemHandler handler = items.getHandler();
            for (int slot = 0; slot < handler.getSlots(); slot++) {
                if (filter.matches(handler.getStackInSlot(slot))) {
                    return true;
                }
            }
        } else if (entry instanceof VirtualTank tank && filter.kind() == LensFilter.Kind.FLUID) {
            return filter.matches(tank.getFluidTank().getFluid());
        }
        return false;
    }
}
