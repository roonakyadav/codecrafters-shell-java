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

            } else if (input.equals("type echo")) {
                System.out.println("echo is a shell builtin");

            } else if (input.equals("type exit")) {
                System.out.println("exit is a shell builtin");

            } else if (input.equals("type type")) {
                System.out.println("type is a shell builtin");

            } else if (input.startsWith("type ")) {

                String command = input.substring(5);

                String path = System.getenv("PATH");
                String[] dirs = path.split(File.pathSeparator);

                boolean found = false;

                for (String dir : dirs) {
                    File file = new File(dir, command);

                    if (file.exists() && file.canExecute()) {
                        System.out.println(command + " is " + file.getAbsolutePath());
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    System.out.println(command + ": not found");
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
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);

                    if (parsedCommand.stdoutFile == null) {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    } else {
                        pb.redirectOutput(parsedCommand.stdoutFile);
                    }

                    Process p = pb.start();
                    p.waitFor();
                } else {
                    System.out.println(command + ": command not found");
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

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (!inSingleQuotes && !inDoubleQuotes && ch == '1' && !buildingArgument && i + 1 < input.length() && input.charAt(i + 1) == '>') {
                expectingStdoutFile = true;
                i++;
            } else if (!inSingleQuotes && !inDoubleQuotes && ch == '>') {
                if (buildingArgument) {
                    finishToken(parsedCommand, current, expectingStdoutFile);
                    expectingStdoutFile = false;
                    buildingArgument = false;
                }
                expectingStdoutFile = true;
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
                    finishToken(parsedCommand, current, expectingStdoutFile);
                    expectingStdoutFile = false;
                    buildingArgument = false;
                }
            } else {
                current.append(ch);
                buildingArgument = true;
            }
        }

        if (buildingArgument) {
            finishToken(parsedCommand, current, expectingStdoutFile);
        }

        return parsedCommand;
    }

    private static void finishToken(ParsedCommand parsedCommand, StringBuilder current, boolean expectingStdoutFile) {
        if (expectingStdoutFile) {
            parsedCommand.stdoutFile = new File(current.toString());
        } else {
            parsedCommand.arguments.add(current.toString());
        }
        current.setLength(0);
    }

    private static boolean canEscapeInDoubleQuotes(char ch) {
        return ch == '$' || ch == '`' || ch == '"' || ch == '\\' || ch == '\n';
    }

    private static class ParsedCommand {
        private final List<String> arguments = new ArrayList<>();
        private File stdoutFile;
    }
}
