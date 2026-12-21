package pic.squad;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.fabricmc.api.ModInitializer;

import pic.squad.feature.WorldTransfer;

public class WorldBag implements ModInitializer {
	public static final Logger LOGGER = LoggerFactory.getLogger("World Bag");

	@Override
	public void onInitialize() {
		WorldTransfer.register();
	}
}
