package de.firemage.autograder.cmd;

import de.firemage.autograder.api.AbstractProblemType;
import de.firemage.autograder.api.LinterConfigurationException;
import de.firemage.autograder.core.ProblemType;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.fail;

class TestSampleConfig {
    private static void assertProblemTypes(List<? extends AbstractProblemType> expected, List<? extends AbstractProblemType> actual) {
        var actualSet = new TreeSet<>(actual);

        Collection<AbstractProblemType> difference = new ArrayList<>();
        for (AbstractProblemType value : expected) {
            if (!actualSet.remove(value)) {
                difference.add(value);
            }
        }

        if (!difference.isEmpty()) {
            fail("The following problem types are missing from the `sample_config.yaml`: " + difference);
        }

        if (!actualSet.isEmpty()) {
            fail("The following problem types should not be in the `sample_config.yaml`: " + actualSet);
        }
    }

    @Test
    void hasAllProblemTypes() throws IOException, LinterConfigurationException {
        var present = CheckConfigurationYaml.parse(Files.readString(Path.of("..", "sample_config.yaml"))).problemsToReport();

        assertProblemTypes(Arrays.asList(ProblemType.values()), present);
    }
}
