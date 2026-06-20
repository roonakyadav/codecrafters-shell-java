import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {
    private static final List<Job> jobs = new ArrayList<>();

    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            reapCompletedJobs();
            System.out.print("$ ");
            String input = sc.nextLine();

            if (input.equals("exit")) {
                break;

            } else if (isPipeline(input)) {
                executePipeline(input);

            } else if (input.startsWith("echo ")) {
                ParsedCommand parsedCommand = parseCommandLine(input);
                String output = String.join(" ", parsedCommand.arguments.subList(1, parsedCommand.arguments.size()));

                if (parsedCommand.stdoutFile == null) {
                    System.out.println(output);
                } else {
                    try (PrintStream out = new PrintStream(new FileOutputStream(parsedCommand.stdoutFile, parsedCommand.appendStdout))) {
                        out.println(output);
                    }
                }

                prepareRedirectFile(parsedCommand.stderrFile, parsedCommand.appendStderr);

            } else if (input.equals("type echo")) {
                System.out.println("echo is a shell builtin");

            } else if (input.equals("type exit")) {
                System.out.println("exit is a shell builtin");

            } else if (input.equals("type type")) {
                System.out.println("type is a shell builtin");

            } else if (input.equals("type jobs")) {
                System.out.println("jobs is a shell builtin");

            } else if (input.equals("jobs")) {
                for (int i = 0; i < jobs.size(); i++) {
                    System.out.println(formatJob(jobs.get(i), i == jobs.size() - 1, i == jobs.size() - 2));
                }

                for (int i = 0; i < jobs.size(); ) {
                    if (!jobs.get(i).process.isAlive()) {
                        jobs.remove(i);
                    } else {
                        i++;
                    }
                }

            } else if (input.startsWith("type ")) {
                ParsedCommand parsedCommand = parseCommandLine(input);
                String command = parsedCommand.arguments.get(1);

                String path = System.getenv("PATH");
                String[] dirs = path.split(File.pathSeparator);

                boolean found = false;
                String resolvedPath = null;

                for (String dir : dirs) {
                    File file = new File(dir, command);

                    if (file.exists() && file.canExecute()) {
                        resolvedPath = file.getAbsolutePath();
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    writeError(parsedCommand.stderrFile, parsedCommand.appendStderr, command + ": not found");
                } else if (parsedCommand.stdoutFile == null) {
                    System.out.println(command + " is " + resolvedPath);
                } else {
                    try (PrintStream out = new PrintStream(new FileOutputStream(parsedCommand.stdoutFile, parsedCommand.appendStdout))) {
                        out.println(command + " is " + resolvedPath);
                    }
                }

                if (found) {
                    prepareRedirectFile(parsedCommand.stderrFile, parsedCommand.appendStderr);
                }

            } else {

                ParsedCommand parsedCommand = parseCommandLine(input);
                List<String> parts = parsedCommand.arguments;
                boolean background = !parts.isEmpty() && parts.get(parts.size() - 1).equals("&");
                String backgroundCommand = background ? input.trim().substring(0, input.trim().length() - 1).trim() : null;

                if (background) {
                    parts.remove(parts.size() - 1);
                }

                String command = parts.get(0);

                String path = System.getenv("PATH");
                String[] dirs = path.split(File.pathSeparator);

                boolean found = false;

                for (String dir : dirs) {
                    File file = new File(dir, command);

                    if (file.exists() && file.canExecute()) {
                        found = true;
                        break;
                    }
                }

                if (found) {
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                    if (parsedCommand.stderrFile == null) {
                        pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    } else if (parsedCommand.appendStderr) {
                        pb.redirectError(ProcessBuilder.Redirect.appendTo(parsedCommand.stderrFile));
                    } else {
                        pb.redirectError(parsedCommand.stderrFile);
                    }

                    if (parsedCommand.stdoutFile == null) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    } else if (parsedCommand.appendStdout) {
                        pb.redirectOutput(ProcessBuilder.Redirect.appendTo(parsedCommand.stdoutFile));
                    } else {
                        pb.redirectOutput(parsedCommand.stdoutFile);
                    }

                    Process p = pb.start();

                    if (background) {
                        int jobNumber = allocateJobNumber();
                        addJobSorted(new Job(jobNumber, p.pid(), p, backgroundCommand));
                        System.out.println("[" + jobNumber + "] " + p.pid());
                    } else {
                        p.waitFor();
                    }
                } else {
                    writeError(parsedCommand.stderrFile, parsedCommand.appendStderr, command + ": command not found");
                }
            }
        }

        sc.close();
    }

    private static ParsedCommand parseCommandLine(String input) {
        ParsedCommand parsedCommand = new ParsedCommand();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean buildingArgument = false;
        boolean expectingStdoutFile = false;
        boolean appendStdout = false;
        boolean expectingStderrFile = false;
        boolean appendStderr = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (!inSingleQuotes && !inDoubleQuotes && ch == '1' && !buildingArgument && i + 2 < input.length() && input.charAt(i + 1) == '>' && input.charAt(i + 2) == '>') {
                expectingStdoutFile = true;
                appendStdout = true;
                expectingStderrFile = false;
                appendStderr = false;
                i += 2;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '1' && !buildingArgument && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                expectingStdoutFile = true;
                appendStdout = false;
                expectingStderrFile = false;
                appendStderr = false;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '2' && !buildingArgument && i + 2 < input.length() && input.charAt(i + 1) == '>' && input.charAt(i + 2) == '>') {
                expectingStderrFile = true;
                appendStderr = true;
                expectingStdoutFile = false;
                appendStdout = false;
                i += 2;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '2' && !buildingArgument && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                expectingStderrFile = true;
                appendStderr = false;
                expectingStdoutFile = false;
                appendStdout = false;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '>' && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                if (buildingArgument) {
                    finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile, appendStdout, appendStderr);
                    expectingStdoutFile = false;
                    expectingStderrFile = false;
                    appendStdout = false;
                    appendStderr = false;
                    buildingArgument = false;
                }
                expectingStdoutFile = true;
                appendStdout = true;
                expectingStderrFile = false;
                appendStderr = false;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '>') {
                if (buildingArgument) {
                    finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile, appendStdout, appendStderr);
                    expectingStdoutFile = false;
                    expectingStderrFile = false;
                    appendStdout = false;
                    appendStderr = false;
                    buildingArgument = false;
                }
                expectingStdoutFile = true;
                expectingStderrFile = false;
                appendStdout = false;
                appendStderr = false;
            } else if (ch == '\\' && inDoubleQuotes && i + 1 < input.length() && canEscapeInDoubleQuotes(input.charAt(i + 1))) {
                current.append(input.charAt(++i));
                buildingArgument = true;
            } else if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes && i + 1 < input.length()) {
                current.append(input.charAt(++i));
                buildingArgument = true;
            } else if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                buildingArgument = true;
            } else if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                buildingArgument = true;
            } else if (Character.isWhitespace(ch) && !inSingleQuotes && !inDoubleQuotes) {
                if (buildingArgument) {
                    finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile, appendStdout, appendStderr);
                    expectingStdoutFile = false;
                    expectingStderrFile = false;
                    appendStdout = false;
                    appendStderr = false;
                    buildingArgument = false;
                }
            } else {
                current.append(ch);
                buildingArgument = true;
            }
        }

        if (buildingArgument) {
            finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile, appendStdout, appendStderr);
        }

        return parsedCommand;
    }

    private static void finishToken(ParsedCommand parsedCommand, StringBuilder current, boolean expectingStdoutFile, boolean expectingStderrFile, boolean appendStdout, boolean appendStderr) {
        String token = current.toString();

        if (expectingStdoutFile) {
            parsedCommand.stdoutFile = new File(token);
            parsedCommand.appendStdout = appendStdout;
        } else if (expectingStderrFile) {
            parsedCommand.stderrFile = new File(token);
            parsedCommand.appendStderr = appendStderr;
        } else {
            parsedCommand.arguments.add(token);
        }
        current.setLength(0);
    }

    private static void writeError(File stderrFile, boolean append, String message) throws Exception {
        if (stderrFile == null) {
            System.out.println(message);
        } else {
            try (PrintStream err = new PrintStream(new FileOutputStream(stderrFile, append))) {
                err.println(message);
            }
        }
    }

    private static void prepareRedirectFile(File file, boolean append) throws Exception {
        if (file != null) {
            try (PrintStream ignored = new PrintStream(new FileOutputStream(file, append))) {
                // create or update the redirected file
            }
        }
    }

    private static void executePipeline(String input) throws Exception {
        int separator = findPipelineSeparator(input);
        String leftInput = input.substring(0, separator);
        String rightInput = input.substring(separator + 1);

        ParsedCommand leftCommand = parseCommandLine(leftInput);
        ParsedCommand rightCommand = parseCommandLine(rightInput);

        if (leftCommand.arguments.isEmpty() || rightCommand.arguments.isEmpty()) {
            return;
        }

        if (!commandExists(leftCommand.arguments.get(0))) {
            writeError(leftCommand.stderrFile, leftCommand.appendStderr, leftCommand.arguments.get(0) + ": command not found");
            return;
        }

        if (!commandExists(rightCommand.arguments.get(0))) {
            writeError(rightCommand.stderrFile, rightCommand.appendStderr, rightCommand.arguments.get(0) + ": command not found");
            return;
        }

        ProcessBuilder leftBuilder = new ProcessBuilder(leftCommand.arguments);
        leftBuilder.redirectInput(ProcessBuilder.Redirect.INHERIT);
        if (leftCommand.stderrFile == null) {
            leftBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        } else if (leftCommand.appendStderr) {
            leftBuilder.redirectError(ProcessBuilder.Redirect.appendTo(leftCommand.stderrFile));
        } else {
            leftBuilder.redirectError(leftCommand.stderrFile);
        }

        ProcessBuilder rightBuilder = new ProcessBuilder(rightCommand.arguments);
        if (rightCommand.stderrFile == null) {
            rightBuilder.redirectError(ProcessBuilder.Redirect.INHERIT);
        } else if (rightCommand.appendStderr) {
            rightBuilder.redirectError(ProcessBuilder.Redirect.appendTo(rightCommand.stderrFile));
        } else {
            rightBuilder.redirectError(rightCommand.stderrFile);
        }

        if (rightCommand.stdoutFile == null) {
            rightBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        } else if (rightCommand.appendStdout) {
            rightBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(rightCommand.stdoutFile));
        } else {
            rightBuilder.redirectOutput(rightCommand.stdoutFile);
        }

        List<Process> processes = ProcessBuilder.startPipeline(List.of(leftBuilder, rightBuilder));
        for (Process process : processes) {
            process.waitFor();
        }
    }

    private static boolean isPipeline(String input) {
        return findPipelineSeparator(input) >= 0;
    }

    private static int findPipelineSeparator(String input) {
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes && i + 1 < input.length()) {
                i++;
            } else if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
            } else if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
            } else if (ch == '|' && !inSingleQuotes && !inDoubleQuotes) {
                return i;
            }
        }

        return -1;
    }

    private static boolean commandExists(String command) {
        String path = System.getenv("PATH");
        String[] dirs = path.split(File.pathSeparator);

        for (String dir : dirs) {
            File file = new File(dir, command);

            if (file.exists() && file.canExecute()) {
                return true;
            }
        }

        return false;
    }

    private static void reapCompletedJobs() {
        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            if (!job.process.isAlive()) {
                System.out.println(formatJob(job, i == jobs.size() - 1, i == jobs.size() - 2));
            }
        }

        for (int i = 0; i < jobs.size(); ) {
            if (!jobs.get(i).process.isAlive()) {
                jobs.remove(i);
            } else {
                i++;
            }
        }
    }

    private static int allocateJobNumber() {
        if (jobs.isEmpty()) {
            return 1;
        }

        return jobs.get(jobs.size() - 1).number + 1;
    }

    private static void addJobSorted(Job job) {
        int index = 0;
        while (index < jobs.size() && jobs.get(index).number < job.number) {
            index++;
        }
        jobs.add(index, job);
    }

    private static String formatJob(Job job, boolean isCurrent, boolean isPrevious) {
        String marker = isCurrent ? "+" : isPrevious ? "-" : " ";
        String command = job.command + (job.process.isAlive() ? " &" : "");
        return "[" + job.number + "]" + marker + "  " + padRight(job.process.isAlive() ? "Running" : "Done", 24) + " " + command;
    }

    private static String padRight(String value, int width) {
        StringBuilder padded = new StringBuilder(value);
        while (padded.length() < width) {
            padded.append(' ');
        }
        return padded.toString();
    }

    private static boolean canEscapeInDoubleQuotes(char ch) {
        return ch == '$' || ch == '`' || ch == '"' || ch == '\\' || ch == '\n';
    }

    private static class ParsedCommand {
        private final List<String> arguments = new ArrayList<>();
        private File stdoutFile;
        private File stderrFile;
        private boolean appendStdout;
        private boolean appendStderr;
    }

    private static class Job {
        private final int number;
        private final long pid;
        private final Process process;
        private final String command;

        private Job(int number, long pid, Process process, String command) {
            this.number = number;
            this.pid = pid;
            this.process = process;
            this.command = command;
        }
    }
}
