package dev.ossphone.camera;

import java.awt.image.BufferedImage;

/** A picture and the time it shows (as System.nanoTime() has it). */
public record Shot(BufferedImage image, long at) {
}
