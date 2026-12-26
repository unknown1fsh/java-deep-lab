package com.javadeeplab.security.unsafe.service.impl;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Calculation;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Row;
import com.javadeeplab.security.unsafe.model.UnsafeExperiment;
import com.javadeeplab.trace.service.TraceText;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs each vulnerability twice, once written the unsafe way and once the safe way. The attack input is
 * a fixed constant chosen by the lab; nothing from the HTTP request reaches a query, a mapper or a path.
 */
final class UnsafeExperimentRunner {
    static final String INJECTION = "nobody' OR '1'='1";
    static final String TRAVERSAL = "../secret.txt";
    static final String SIGNUP_BODY = "{\"username\":\"mallory\",\"role\":\"ADMIN\"}";
    static final int SEEDED_CUSTOMERS = 3;
    private static final String SECRET = "demo secret";

    private final UnsafeLabStore store;

    UnsafeExperimentRunner(UnsafeLabStore store) {
        this.store = store;
    }

    Run run(UnsafeExperiment experiment) throws SQLException {
        return switch (experiment) {
            case SQLI -> sqli();
            case IDOR -> idor();
            case MASS_ASSIGNMENT -> massAssignment();
            case PATH_TRAVERSAL -> pathTraversal();
        };
    }

    private Run sqli() throws SQLException {
        return store.readOnly(connection -> {
            int unsafe = UnsafeLabStore.countByConcatenatedUsername(connection, INJECTION);
            int safe = UnsafeLabStore.countByBoundUsername(connection, INJECTION);
            int after = UnsafeLabStore.countCustomers(connection);
            var run = new Run();
            run.row(text("sec06.row.unsafe.sqli"), unsafe > 0);
            run.row(text("sec06.row.safe.sqli"), safe > 0);
            run.calc(
                    text("sec06.calc.sqli.sql"),
                    "String",
                    UnsafeLabStore.unsafeSql(INJECTION),
                    UnsafeLabStore.unsafeSql(INJECTION));
            run.calc(text("sec06.calc.sqli.unsafe"), "int", unsafe, SEEDED_CUSTOMERS);
            run.calc(text("sec06.calc.sqli.safe"), "int", safe, 0);
            run.calc(text("sec06.calc.rows-after"), "int", after, SEEDED_CUSTOMERS);
            return run;
        });
    }

    private Run idor() throws SQLException {
        return store.readOnly(connection -> {
            long bobsOrder = UnsafeLabStore.orderIdOf(connection, "bob");
            int unsafe = UnsafeLabStore.countOrderById(connection, bobsOrder);
            int safe = UnsafeLabStore.countOrderByIdAndOwner(connection, bobsOrder, "alice");
            int after = UnsafeLabStore.countCustomers(connection);
            var run = new Run();
            run.row(text("sec06.row.unsafe.idor"), unsafe > 0);
            run.row(text("sec06.row.safe.idor"), safe > 0);
            run.calc(text("sec06.calc.idor.unsafe"), "int", unsafe, 1);
            run.calc(text("sec06.calc.idor.safe"), "int", safe, 0);
            run.calc(text("sec06.calc.idor.status"), "int", safe == 0 ? 404 : 200, 404);
            run.calc(text("sec06.calc.rows-after"), "int", after, SEEDED_CUSTOMERS);
            return run;
        });
    }

    private Run massAssignment() {
        var mapper = JsonMapper.builder().build();
        boolean failsOnUnknown = mapper.isEnabled(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);
        LabAccount unsafe = mapper.readValue(SIGNUP_BODY, LabAccount.class);
        SignupRequest request = mapper.readValue(SIGNUP_BODY, SignupRequest.class);
        LabAccount safe = LabAccount.signUp(request.username());
        var run = new Run();
        run.row(text("sec06.row.unsafe.mass-assignment"), "ADMIN".equals(unsafe.role));
        run.row(text("sec06.row.safe.mass-assignment"), "ADMIN".equals(safe.role));
        run.calc(text("sec06.calc.mass.unknown"), "boolean", failsOnUnknown, false);
        run.calc(text("sec06.calc.mass.unsafe"), "String", unsafe.role, "ADMIN");
        run.calc(text("sec06.calc.mass.safe"), "String", safe.role, "USER");
        run.calc(text("sec06.calc.mass.username"), "String", safe.username, "mallory");
        return run;
    }

    private Run pathTraversal() {
        Path root;
        try {
            root = Files.createTempDirectory("jdl-unsafe-lab-");
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not create the path traversal folder", failure);
        }
        int bytesRead;
        boolean unsafeInside;
        boolean safeAllowed;
        try {
            Path base = Files.createDirectories(root.resolve("public"));
            Files.writeString(base.resolve("readme.txt"), "public file", UTF_8);
            Files.writeString(root.resolve("secret.txt"), SECRET, UTF_8);

            Path unsafePath = base.resolve(TRAVERSAL);
            bytesRead = Files.readAllBytes(unsafePath).length;
            unsafeInside = unsafePath.normalize().startsWith(base);

            Path safePath = base.resolve(TRAVERSAL).normalize();
            safeAllowed = safePath.startsWith(base);
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not prepare the path traversal folder", failure);
        } finally {
            delete(root);
        }
        boolean cleaned = !Files.exists(root);

        var run = new Run();
        run.row(text("sec06.row.unsafe.path-traversal"), !unsafeInside && bytesRead > 0);
        run.row(text("sec06.row.safe.path-traversal"), safeAllowed);
        run.calc(text("sec06.calc.path.bytes"), "int", bytesRead, SECRET.getBytes(UTF_8).length);
        run.calc(text("sec06.calc.path.unsafe-inside"), "boolean", unsafeInside, false);
        run.calc(text("sec06.calc.path.safe"), "String", safeAllowed ? "READ" : "REJECTED", "REJECTED");
        run.calc(text("sec06.calc.path.cleaned"), "boolean", cleaned, true);
        return run;
    }

    private static void delete(Path root) {
        try (Stream<Path> paths = Files.walk(root)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        } catch (IOException failure) {
            throw new UncheckedIOException("Could not delete the path traversal folder", failure);
        }
    }

    private static String text(String key) {
        return TraceText.get(key);
    }

    /** Entity-like class: binding a request straight into it exposes every field, role included. */
    public static final class LabAccount {
        public String username;
        public String role = "USER";

        static LabAccount signUp(String username) {
            var account = new LabAccount();
            account.username = username;
            return account;
        }
    }

    /** The allow-list: the only field a sign-up request may set. */
    public record SignupRequest(String username) {}

    static final class Run {
        private final List<Row> rows = new ArrayList<>();
        private final List<Calculation> calculations = new ArrayList<>();

        private void row(String label, boolean attackSucceeded) {
            boolean expectedSuccess = rows.isEmpty();
            rows.add(new Row(label, List.of(expectedSuccess, attackSucceeded, expectedSuccess == attackSucceeded)));
        }

        private void calc(String expression, String type, Object value, Object expectedValue) {
            calculations.add(new Calculation(
                    expression,
                    type,
                    String.valueOf(value),
                    String.valueOf(expectedValue),
                    value.equals(expectedValue)));
        }

        List<Row> rows() {
            return List.copyOf(rows);
        }

        List<Calculation> calculations() {
            return List.copyOf(calculations);
        }
    }
}
