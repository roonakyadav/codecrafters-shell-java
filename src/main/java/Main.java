import java.util.Scanner;
import java.io.File;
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
                List<String> parts = parseArguments(input);
                System.out.println(String.join(" ", parts.subList(1, parts.size())));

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

                List<String> parts = parseArguments(input);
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
                    pb.inheritIO();

                    Process p = pb.start();
                    p.waitFor();
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }

        sc.close();
    }

    private static List<String> parseArguments(String input) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean buildingArgument = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);

            if (ch == '\\' && inDoubleQuotes && i + 1 < input.length() && canEscapeInDoubleQuotes(input.charAt(i + 1))) {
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
                    args.add(current.toString());
                    current.setLength(0);
                    buildingArgument = false;
                }
            } else {
                current.append(ch);
                buildingArgument = true;
            }
        }

        if (buildingArgument) {
            args.add(current.toString());
        }

        return args;
    }

    private static boolean canEscapeInDoubleQuotes(char ch) {
        return ch == '$' || ch == '`' || ch == '"' || ch == '\\' || ch == '\n';
    }
}
