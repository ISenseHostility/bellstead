package com.isensehostility.bellstead.village;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

@ExtendWith(StartGame.class)
class VillagesDataTest {
    private final VillagesData data = new VillagesData();
    private final RandomSource random = RandomSource.create(1);

    private UUID someoneIn(Village village) {
        UUID id = UUID.randomUUID();
        data.track(village, village.addResident(id, new Resident.Name("Wren", "Fenwick"), village.center));
        return id;
    }

    @Test
    void nobodyBelongsToAVillageThatIsGone() {
        Village gone = data.found(new BlockPos(0, 64, 0), 0, random);
        Village other = data.found(new BlockPos(500, 64, 0), 0, random);
        UUID wasThere = someoneIn(gone);
        UUID elsewhere = someoneIn(other);
        data.disband(gone);
        assertNull(data.find(wasThere));
        assertNull(data.villageAt(gone.center, 96));
        assertNotNull(data.find(elsewhere));
        assertSame(other, data.find(elsewhere).village());
    }
}
