import me.gorgeousone.tangledmaze.command.BuildMazeCommand;
import me.gorgeousone.tangledmaze.generation.building.BlockPalette;
import me.gorgeousone.tangledmaze.util.VersionUtil;
import me.gorgeousone.tangledmaze.util.text.TextException;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PaletteInputTest {
	@Test
	void acceptsWeightedBlocksFromTheGui() throws TextException {
		boolean wasLegacy = VersionUtil.IS_LEGACY_SERVER;
		try {
			VersionUtil.IS_LEGACY_SERVER = true;
			BlockPalette palette = BuildMazeCommand.parseBlockPalette(Arrays.asList("3*stone", "cobblestone"));
			assertEquals(4, palette.size());
			assertEquals(2, palette.getAllBlocks().size());
			assertEquals(3, palette.getAllBlocks().getFirst().getValue().intValue());
		} finally {
			VersionUtil.IS_LEGACY_SERVER = wasLegacy;
		}
	}

	@Test
	void reportsMissingBlocksAndMalformedWeights() {
		for (String input : Arrays.asList("", "2*", "*stone", "2**stone", "99999999999*stone")) {
			assertThrows(TextException.class, () -> BuildMazeCommand.parseBlockPalette(Collections.singletonList(input)));
		}
	}
}
