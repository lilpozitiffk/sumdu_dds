package ua.sumdu.traveler.sharding;

import java.util.UUID;

public final class ShardIds {

    private ShardIds() {
    }

    public static UUID newPlanId() {
        return UUID.randomUUID();
    }

    public static UUID newLocationId(UUID planId) {
        UUID random = UUID.randomUUID();
        long low = (random.getLeastSignificantBits() & ~0xFL) | (planId.getLeastSignificantBits() & 0xFL);
        return new UUID(random.getMostSignificantBits(), low);
    }
}
