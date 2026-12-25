package com.berguemzina.micamara;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Que no se quede ningún texto sin su traducción al árabe. */
public final class ArabeTest {
    private static final Path RAIZ = Files.exists(Path.of("src/main")) ? Path.of("src/main") : Path.of("app/src/main");

    private static void buscar(Path donde, String patron, Set<String> en) throws IOException {
        List<Path> l;
        try (Stream<Path> s = Files.walk(donde)) {
            l = s.filter(Files::isRegularFile).filter(x -> x.toString().matches(".*\\.(java|xml)")).toList();
        }
        for (Path p : l) {
            Matcher m = Pattern.compile(patron).matcher(new String(Files.readAllBytes(p), StandardCharsets.UTF_8));
            while (m.find()) en.add(m.group(1));
        }
    }

    @Test public void todoEstaTraducido() throws IOException {
        Set<String> hay = new HashSet<>(), usados = new TreeSet<>();
        for (String l : Files.readAllLines(RAIZ.resolve("res/raw/arabe.txt"))) {
            String[] x = l.split("\t", -1);
            assertEquals(l, 2, x.length);
            assertFalse(l, x[1].isBlank());
            assertEquals(l, x[0].startsWith(" "), x[1].startsWith(" "));
            assertEquals(l, x[0].endsWith(" "), x[1].endsWith(" "));
            assertEquals(l, x[0].split("%", -1).length, x[1].split("%", -1).length);
            hay.add(x[0]);
        }
        buscar(RAIZ.resolve("java"), "(?<![\\w.])t\\(\"((?:[^\"\\\\]|\\\\.)*)\"\\)", usados);
        buscar(RAIZ.resolve("res/layout"), "android:(?:text|hint|contentDescription)=\"([^\"@?]+)\"", usados);
        usados.remove("admin");
        usados.removeAll(hay);
        assertEquals(Set.of(), usados);
    }
}
