import java.util.Scanner;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {
    private static final List<Job> jobs = new ArrayList<>();
    private static File currentDirectory = new File(System.getProperty("user.dir"));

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

            } else if (input.equals("type pwd")) {
                System.out.println("pwd is a shell builtin");

            } else if (input.equals("type cd")) {
                System.out.println("cd is a shell builtin");

            } else if (input.equals("pwd")) {
                System.out.println(currentDirectory.getAbsolutePath());

            } else if (input.equals("cd") || input.startsWith("cd ")) {
                ParsedCommand parsedCommand = parseCommandLine(input);

                if (parsedCommand.arguments.size() < 2) {
                    writeError(null, false, "cd: missing operand");
                } else {
                    String target = parsedCommand.arguments.get(1);
                    File targetDir = resolvePath(target);

                    if (targetDir.exists() && targetDir.isDirectory()) {
                        currentDirectory = canonicalize(targetDir);
                    } else {
                        writeError(null, false, "cd: " + target + ": No such file or directory");
                    }
                }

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
                    pb.directory(currentDirectory);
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
        List<String> segments = splitPipelineSegments(input);
        List<ParsedCommand> commands = new ArrayList<>();

        for (String segment : segments) {
            ParsedCommand parsedCommand = parseCommandLine(segment);
            if (!parsedCommand.arguments.isEmpty()) {
                commands.add(parsedCommand);
            }
        }

        if (commands.size() < 2) {
            return;
        }

        boolean hasBuiltin = false;
        for (ParsedCommand command : commands) {
            if (isBuiltinCommand(command.arguments.get(0))) {
                hasBuiltin = true;
                break;
            }
        }

        if (hasBuiltin) {
            executePipelineWithBuiltins(commands);
        } else {
            executeExternalPipeline(commands);
        }
    }

    private static boolean isPipeline(String input) {
        return splitPipelineSegments(input).size() > 1;
    }

    private static List<String> splitPipelineSegments(String input) {
        List<String> segments = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\\' && !inSingleQuotes && !inDoubleQuotes && i + 1 < input.length()) {
                current.append(ch);
                current.append(input.charAt(++i));
            } else if (ch == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                current.append(ch);
            } else if (ch == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                current.append(ch);
            } else if (ch == '|' && !inSingleQuotes && !inDoubleQuotes) {
                segments.add(current.toString());
                current.setLength(0);
            } else {
                current.append(ch);
            }
        }

        segments.add(current.toString());
        return segments;
    }

    private static boolean isBuiltinCommand(String command) {
        return command.equals("echo") || command.equals("type") || command.equals("jobs") || command.equals("exit") || command.equals("pwd") || command.equals("cd");
    }

    private static void executeExternalPipeline(List<ParsedCommand> commands) throws Exception {
        List<ProcessBuilder> builders = new ArrayList<>();

        for (int i = 0; i < commands.size(); i++) {
            ParsedCommand parsedCommand = commands.get(i);
            String command = parsedCommand.arguments.get(0);

            if (!commandExists(command)) {
                writeError(parsedCommand.stderrFile, parsedCommand.appendStderr, command + ": command not found");
                return;
            }

            ProcessBuilder builder = new ProcessBuilder(parsedCommand.arguments);

            if (i == 0) {
                builder.redirectInput(ProcessBuilder.Redirect.INHERIT);
            }

            if (parsedCommand.stderrFile == null) {
                builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            } else if (parsedCommand.appendStderr) {
                builder.redirectError(ProcessBuilder.Redirect.appendTo(parsedCommand.stderrFile));
            } else {
                builder.redirectError(parsedCommand.stderrFile);
            }

            if (i == commands.size() - 1) {
                if (parsedCommand.stdoutFile == null) {
                    builder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                } else if (parsedCommand.appendStdout) {
                    builder.redirectOutput(ProcessBuilder.Redirect.appendTo(parsedCommand.stdoutFile));
                } else {
                    builder.redirectOutput(parsedCommand.stdoutFile);
                }
            }

            builders.add(builder);
        }

        List<Process> processes = ProcessBuilder.startPipeline(builders);
        for (Process process : processes) {
            process.waitFor();
        }
    }

    private static void executePipelineWithBuiltins(List<ParsedCommand> commands) throws Exception {
        File inputFile = null;

        for (int i = 0; i < commands.size(); i++) {
            ParsedCommand command = commands.get(i);
            boolean last = i == commands.size() - 1;
            File outputFile = last ? command.stdoutFile : File.createTempFile("codecrafters-pipe-", ".tmp");

            if (!last) {
                outputFile.deleteOnExit();
            }

            String name = command.arguments.get(0);

            if (name.equals("echo")) {
                String output = String.join(" ", command.arguments.subList(1, command.arguments.size()));
                writeTextOutput(output, outputFile, command.appendStdout);
                prepareRedirectFile(command.stderrFile, command.appendStderr);
            } else if (name.equals("type")) {
                runTypeBuiltin(command, outputFile);
            } else if (name.equals("jobs")) {
                runJobsBuiltin(command, outputFile);
            } else if (name.equals("pwd")) {
                writeTextOutput(currentDirectory.getAbsolutePath(), outputFile, command.appendStdout);
                prepareRedirectFile(command.stderrFile, command.appendStderr);
            } else if (name.equals("cd")) {
                if (command.arguments.size() >= 2) {
                    String target = command.arguments.get(1);
                    File targetDir = resolvePath(target);

                    if (targetDir.exists() && targetDir.isDirectory()) {
                        currentDirectory = canonicalize(targetDir);
                    } else {
                        writeError(command.stderrFile, command.appendStderr, "cd: " + target + ": No such file or directory");
                    }
                } else {
                    writeError(command.stderrFile, command.appendStderr, "cd: missing operand");
                }
            } else if (name.equals("exit")) {
                // exit inside a pipeline should not terminate the shell process
            } else {
                if (!commandExists(name)) {
                    writeError(command.stderrFile, command.appendStderr, name + ": command not found");
                    return;
                }

                ProcessBuilder builder = new ProcessBuilder(command.arguments);
                if (inputFile != null) {
                    builder.redirectInput(inputFile);
                } else {
                    builder.redirectInput(ProcessBuilder.Redirect.INHERIT);
                }
                builder.directory(currentDirectory);

                if (command.stderrFile == null) {
                    builder.redirectError(ProcessBuilder.Redirect.INHERIT);
                } else if (command.appendStderr) {
                    builder.redirectError(ProcessBuilder.Redirect.appendTo(command.stderrFile));
                } else {
                    builder.redirectError(command.stderrFile);
                }

                if (last) {
                    if (command.stdoutFile == null) {
                        builder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    } else if (command.appendStdout) {
                        builder.redirectOutput(ProcessBuilder.Redirect.appendTo(command.stdoutFile));
                    } else {
                        builder.redirectOutput(command.stdoutFile);
                    }
                } else {
                    builder.redirectOutput(outputFile);
                }

                Process process = builder.start();
                process.waitFor();
            }

            if (inputFile != null && !inputFile.equals(outputFile)) {
                inputFile.delete();
            }
            inputFile = outputFile;
        }
    }

    private static void runTypeBuiltin(ParsedCommand command, File stdoutFile) throws Exception {
        if (command.arguments.size() < 2) {
            return;
        }

        String target = command.arguments.get(1);
        String output;

        if (target.equals("echo")) {
            output = "echo is a shell builtin";
        } else if (target.equals("exit")) {
            output = "exit is a shell builtin";
        } else if (target.equals("type")) {
            output = "type is a shell builtin";
        } else if (target.equals("jobs")) {
            output = "jobs is a shell builtin";
        } else if (target.equals("pwd")) {
            output = "pwd is a shell builtin";
        } else if (target.equals("cd")) {
            output = "cd is a shell builtin";
        } else {
            String path = System.getenv("PATH");
            String[] dirs = path.split(File.pathSeparator);
            String resolvedPath = null;

            for (String dir : dirs) {
                File file = new File(dir, target);

                if (file.exists() && file.canExecute()) {
                    resolvedPath = file.getAbsolutePath();
                    break;
                }
            }

            if (resolvedPath == null) {
                writeError(command.stderrFile, command.appendStderr, target + ": not found");
                return;
            }

            output = target + " is " + resolvedPath;
        }

        writeTextOutput(output, stdoutFile, command.appendStdout);
        prepareRedirectFile(command.stderrFile, command.appendStderr);
    }

    private static void runJobsBuiltin(ParsedCommand command, File stdoutFile) throws Exception {
        StringBuilder output = new StringBuilder();

        for (int i = 0; i < jobs.size(); i++) {
            output.append(formatJob(jobs.get(i), i == jobs.size() - 1, i == jobs.size() - 2));
            if (i < jobs.size() - 1) {
                output.append(System.lineSeparator());
            }
        }

        if (output.length() == 0 && stdoutFile == null) {
            prepareRedirectFile(command.stderrFile, command.appendStderr);
            return;
        }

        writeTextOutput(output.toString(), stdoutFile, command.appendStdout);
        prepareRedirectFile(command.stderrFile, command.appendStderr);
    }

    private static void writeTextOutput(String output, File stdoutFile, boolean append) throws Exception {
        if (stdoutFile == null) {
            System.out.println(output);
        } else {
            try (PrintStream out = new PrintStream(new FileOutputStream(stdoutFile, append))) {
                out.println(output);
            }
        }
    }

    private static File resolvePath(String target) {
        if (target.equals("~")) {
            return canonicalize(new File(homeDirectory()));
        }

        if (target.startsWith("~/")) {
            return canonicalize(new File(homeDirectory(), target.substring(2)));
        }

        File path = new File(target);

        if (path.isAbsolute()) {
            return canonicalize(path);
        }

        return canonicalize(new File(currentDirectory, target));
    }

    private static File canonicalize(File file) {
        try {
            return file.getCanonicalFile();
        } catch (Exception e) {
            return file.getAbsoluteFile();
        }
    }

    private static String homeDirectory() {
        String home = System.getenv("HOME");
        if (home != null && !home.isEmpty()) {
            return home;
        }

        return System.getProperty("user.home");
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
