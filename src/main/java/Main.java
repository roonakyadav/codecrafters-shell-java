import java.util.Scanner;
import java.io.File;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            String input = sc.nextLine();

            if (input.equals("exit")) {
                break;

            } else if (input.startsWith("echo ")) {
                ParsedCommand parsedCommand = parseCommandLine(input);
                String output = String.join(" ", parsedCommand.arguments.subList(1, parsedCommand.arguments.size()));

                if (parsedCommand.stdoutFile == null) {
                    System.out.println(output);
                } else {
                    try (PrintStream out = new PrintStream(parsedCommand.stdoutFile)) {
                        out.println(output);
                    }
                }

                if (parsedCommand.stderrFile != null) {
                    try (PrintStream err = new PrintStream(parsedCommand.stderrFile)) {
                        // create/truncate stderr redirection target for builtin commands
                    }
                }

            } else if (input.equals("type echo")) {
                System.out.println("echo is a shell builtin");

            } else if (input.equals("type exit")) {
                System.out.println("exit is a shell builtin");

            } else if (input.equals("type type")) {
                System.out.println("type is a shell builtin");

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
                    writeError(parsedCommand.stderrFile, command + ": not found");
                } else if (parsedCommand.stdoutFile == null) {
                    System.out.println(command + " is " + resolvedPath);
                } else {
                    try (PrintStream out = new PrintStream(parsedCommand.stdoutFile)) {
                        out.println(command + " is " + resolvedPath);
                    }
                }

            } else {

                ParsedCommand parsedCommand = parseCommandLine(input);
                List<String> parts = parsedCommand.arguments;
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
                    } else {
                        pb.redirectError(parsedCommand.stderrFile);
                    }

                    if (parsedCommand.stdoutFile == null) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        pb.redirectOutput(parsedCommand.stdoutFile);
                    }

                    Process p = pb.start();
                    p.waitFor();
                } else {
                    writeError(parsedCommand.stderrFile, command + ": command not found");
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
        boolean expectingStderrFile = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (!inSingleQuotes && !inDoubleQuotes && ch == '1' && !buildingArgument && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                expectingStdoutFile = true;
                expectingStderrFile = false;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '2' && !buildingArgument && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                expectingStderrFile = true;
                expectingStdoutFile = false;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '>') {
                if (buildingArgument) {
                    finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile);
                    expectingStdoutFile = false;
                    expectingStderrFile = false;
                    buildingArgument = false;
                }
                expectingStdoutFile = true;
                expectingStderrFile = false;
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
                    finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile);
                    expectingStdoutFile = false;
                    expectingStderrFile = false;
                    buildingArgument = false;
                }
            } else {
                current.append(ch);
                buildingArgument = true;
            }
        }

        if (buildingArgument) {
            finishToken(parsedCommand, current, expectingStdoutFile, expectingStderrFile);
        }

        return parsedCommand;
    }

    private static void finishToken(ParsedCommand parsedCommand, StringBuilder current, boolean expectingStdoutFile, boolean expectingStderrFile) {
        String token = current.toString();

        if (expectingStdoutFile) {
            parsedCommand.stdoutFile = new File(token);
        } else if (expectingStderrFile) {
            parsedCommand.stderrFile = new File(token);
        } else {
            parsedCommand.arguments.add(token);
        }
        current.setLength(0);
    }

    private static void writeError(File stderrFile, String message) throws Exception {
        if (stderrFile == null) {
            System.out.println(message);
        } else {
            try (PrintStream err = new PrintStream(stderrFile)) {
                err.println(message);
            }
        }
    }

    private static boolean canEscapeInDoubleQuotes(char ch) {
        return ch == '$' || ch == '`' || ch == '"' || ch == '\\' || ch == '\n';
    }

    private static class ParsedCommand {
        private final List<String> arguments = new ArrayList<>();
        private File stdoutFile;
        private File stderrFile;
    }
}
