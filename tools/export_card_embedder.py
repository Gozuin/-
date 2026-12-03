import json
from pathlib import Path

import numpy as np
import tensorflow as tf
from PIL import Image
from tensorflow.keras.applications import MobileNetV3Small


ROOT = Path(__file__).resolve().parents[1]
CARDS_DIR = ROOT / "app" / "src" / "main" / "assets" / "cards"
MODEL_DIR = ROOT / "app" / "src" / "main" / "assets" / "models"
INPUT_SIZE = 96


def load_icon(path: Path) -> np.ndarray:
    image = Image.open(path).convert("RGB")
    width, height = image.size
    image = image.crop(
        (
            int(width * 0.31),
            int(height * 0.20),
            int(width * 0.65),
            int(height * 0.84),
        )
    ).resize((INPUT_SIZE, INPUT_SIZE), Image.Resampling.LANCZOS)
    return np.asarray(image, dtype=np.float32) / 127.5 - 1.0


def main():
    MODEL_DIR.mkdir(parents=True, exist_ok=True)
    base = MobileNetV3Small(
        input_shape=(INPUT_SIZE, INPUT_SIZE, 3),
        include_top=False,
        weights="imagenet",
        alpha=1.0,
    )
    inputs = tf.keras.Input(shape=(INPUT_SIZE, INPUT_SIZE, 3), dtype=tf.float32)
    x = base(inputs, training=False)
    outputs = tf.keras.layers.GlobalAveragePooling2D()(x)
    model = tf.keras.Model(inputs, outputs)

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite = converter.convert()
    (MODEL_DIR / "card_icon_embedder.tflite").write_bytes(tflite)

    labels = []
    vectors = []
    for path in sorted(CARDS_DIR.glob("*.jpg")):
        vector = model.predict(np.expand_dims(load_icon(path), 0), verbose=0)[0]
        vector = vector / np.linalg.norm(vector)
        labels.append(path.stem)
        vectors.append([round(float(value), 7) for value in vector])

    (MODEL_DIR / "card_embeddings.json").write_text(
        json.dumps({"labels": labels, "vectors": vectors}, separators=(",", ":")),
        encoding="utf-8",
    )
    print(f"Wrote {MODEL_DIR / 'card_icon_embedder.tflite'} ({len(tflite)/1024/1024:.2f} MB)")
    print(f"Wrote {MODEL_DIR / 'card_embeddings.json'} with {len(labels)} classes")


if __name__ == "__main__":
    main()

