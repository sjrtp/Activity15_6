import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

final class MoviePosterStorage {
    private static final Path RESOURCE_ROOT = Path.of(System.getProperty("user.dir"),
            "src", "main", "resources").toAbsolutePath().normalize();
    private static final Path POSTER_ROOT = RESOURCE_ROOT.resolve("posters");
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private static final int MAX_DIMENSION = 5000;

    private MoviePosterStorage() {}

    static String store(File file) throws IOException {
        BufferedImage image = read(file);
        Files.createDirectories(POSTER_ROOT);
        String filename = "movie-" + UUID.randomUUID() + ".png";
        if (!ImageIO.write(image, "png", POSTER_ROOT.resolve(filename).toFile())) {
            throw new IOException("Could not save the selected poster as PNG.");
        }
        return "posters/" + filename;
    }

    static ImageIcon preview(File file, int width, int height) throws IOException {
        return scale(read(file), width, height);
    }

    static ImageIcon preview(BufferedImage image, int width, int height) {
        return image == null ? null : scale(image, width, height);
    }

    static BufferedImage readPoster(File file) throws IOException {
        return read(file);
    }

    private static BufferedImage read(File file) throws IOException {
        if (Files.size(file.toPath()) > MAX_FILE_SIZE) {
            throw new IOException("Choose a poster image smaller than 10 MB.");
        }
        BufferedImage image = ImageIO.read(file);
        if (image == null) throw new IOException("The selected file is not a supported image.");
        if (image.getWidth() > MAX_DIMENSION || image.getHeight() > MAX_DIMENSION) {
            throw new IOException("Poster dimensions must be 5000 pixels or less.");
        }
        return image;
    }

    static ImageIcon load(String coverPath, int width, int height) throws IOException {
        BufferedImage image = readSaved(coverPath);
        return image == null ? null : scale(image, width, height);
    }

    static BufferedImage readSaved(String coverPath) throws IOException {
        if (coverPath == null || coverPath.isBlank()) return null;
        Path imagePath = RESOURCE_ROOT.resolve(coverPath).normalize();
        if (!imagePath.startsWith(POSTER_ROOT) || !Files.isRegularFile(imagePath)) return null;
        return ImageIO.read(imagePath.toFile());
    }

    private static ImageIcon scale(BufferedImage image, int width, int height) {
        double scale = Math.min((double) width / image.getWidth(), (double) height / image.getHeight());
        int scaledWidth = Math.max(1, (int) (image.getWidth() * scale));
        int scaledHeight = Math.max(1, (int) (image.getHeight() * scale));
        Image scaled = image.getScaledInstance(scaledWidth, scaledHeight, Image.SCALE_SMOOTH);
        return new ImageIcon(scaled);
    }
}
