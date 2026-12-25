"""night.py OUT.png: what scripts/generate_menu_backgrounds.py lays over the middle of a menu's picture, as a picture of its own for encode.sh."""
import sys
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "scripts"))
from generate_menu_backgrounds import NIGHT, middle

dark = 0.32 * middle(2560, 1440, 0.22, 0.42)
Image.fromarray(np.concatenate([np.full((1440, 2560, 3), NIGHT, np.uint8), (dark * 255).round().astype(np.uint8)], 2)).save(sys.argv[1])
