import os
import random
from pathlib import Path

import numpy as np
import tensorflow as tf
from PIL import Image


ROOT = Path(__file__).resolve().parents[1]
CARDS_DIR = ROOT / "app" / "src" / "main" / "assets" / "cards"
MODEL_DIR = ROOT / "app" / "src" / "main" / "assets" / "models"
INPUT_SIZE = 96
COPIES_PER_CLASS = 90
EPOCHS = 18
SEED = 20261203


def load_icon(path: Path) -> np.ndarray:
    image = Image.open(path).convert("RGB")
    width, height = image.size
    left = int(width * 0.31)
    top = int(height * 0.20)
    right = int(width * 0.65)
    bottom = int(height * 0.84)
    image = image.crop((left, top, right, bottom)).resize(
        (INPUT_SIZE, INPUT_SIZE), Image.Resampling.LANCZOS
    )
    array = np.asarray(image, dtype=np.float32)
    return array / 127.5 - 1.0


def augment(image: tf.Tensor, label: tf.Tensor):
    image = tf.image.random_flip_left_right(image)
    image = tf.image.resize_with_crop_or_pad(image, INPUT_SIZE + 10, INPUT_SIZE + 10)
    image = tf.image.random_crop(image, [INPUT_SIZE, INPUT_SIZE, 3])
    image = tf.image.random_brightness(image, 0.12)
    image = tf.image.random_contrast(image, 0.82, 1.18)
    image = tf.image.random_saturation(image, 0.82, 1.18)
    image = tf.clip_by_value(image, -1.0, 1.0)
    return image, label


def main():
    random.seed(SEED)
    np.random.seed(SEED)
    tf.random.set_seed(SEED)
    MODEL_DIR.mkdir(parents=True, exist_ok=True)

    card_files = sorted(CARDS_DIR.glob("*.jpg"))
    if len(card_files) != 27:
        raise RuntimeError(f"Expected 27 card icons, found {len(card_files)}")

    labels = [path.stem for path in card_files]
    images = np.stack([load_icon(path) for path in card_files]).astype(np.float32)
    repeated_images = np.repeat(images, COPIES_PER_CLASS, axis=0)
    repeated_labels = np.repeat(np.arange(len(labels)), COPIES_PER_CLASS)

    dataset = tf.data.Dataset.from_tensor_slices((repeated_images, repeated_labels))
    dataset = dataset.shuffle(len(repeated_images), seed=SEED, reshuffle_each_iteration=True)
    dataset = dataset.map(augment, num_parallel_calls=tf.data.AUTOTUNE)
    dataset = dataset.batch(32).prefetch(tf.data.AUTOTUNE)

    base = tf.keras.applications.MobileNetV3Small(
        input_shape=(INPUT_SIZE, INPUT_SIZE, 3),
        include_top=False,
        weights="imagenet",
        alpha=1.0,
    )
    base.trainable = False

    inputs = tf.keras.Input(shape=(INPUT_SIZE, INPUT_SIZE, 3), dtype=tf.float32)
    x = base(inputs, training=False)
    x = tf.keras.layers.GlobalAveragePooling2D()(x)
    x = tf.keras.layers.Dropout(0.25)(x)
    outputs = tf.keras.layers.Dense(len(labels), activation="softmax")(x)
    model = tf.keras.Model(inputs, outputs)
    model.compile(
        optimizer=tf.keras.optimizers.Adam(learning_rate=1e-3),
        loss="sparse_categorical_crossentropy",
        metrics=["accuracy"],
    )
    model.summary()
    model.fit(dataset, epochs=EPOCHS, verbose=2)

    converter = tf.lite.TFLiteConverter.from_keras_model(model)
    converter.optimizations = [tf.lite.Optimize.DEFAULT]
    tflite_model = converter.convert()
    model_path = MODEL_DIR / "card_icon.tflite"
    model_path.write_bytes(tflite_model)
    (MODEL_DIR / "card_labels.txt").write_text("\n".join(labels) + "\n", encoding="utf-8")
    print(f"Wrote {model_path} ({len(tflite_model) / 1024 / 1024:.2f} MB)")
    print(f"Wrote {MODEL_DIR / 'card_labels.txt'}")


if __name__ == "__main__":
    main()

