package app.liferecord.usercli;

import app.liferecord.auth.UserAccounts;
import app.liferecord.common.config.UserProperties;
import java.io.BufferedReader;
import java.io.Console;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * User_CLI:仅在 profile {@code usercli} 下装配,与后端同一个 jar。
 * <pre>
 *   create-user     --username &lt;u&gt; --role owner|member
 *   change-password --username &lt;u&gt;
 * </pre>
 * 密码只从交互提示或标准输入读取,不接受命令行参数。校验失败时不改动 users 表,以非零退出码结束;
 * 任何输出都不包含明文密码或哈希。成功退出码为 0。
 */
@Component
@Profile("usercli")
public class UserCliRunner implements ApplicationRunner {

    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9._-]{1,64}$");
    private static final int MAX_PASSWORD_LENGTH = 256;
    private static final int EXIT_OK = 0;
    private static final int EXIT_FAILED = 1;
    private static final int EXIT_USAGE = 2;

    private final UserAccounts users;
    private final PasswordEncoder encoder;
    private final UserProperties props;
    private final ApplicationContext context;

    public UserCliRunner(UserAccounts users, PasswordEncoder encoder, UserProperties props,
                         ApplicationContext context) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
        this.context = context;
    }

    @Override
    public void run(ApplicationArguments args) {
        int code = execute(Arrays.asList(args.getSourceArgs()));
        // 保证进程以该退出码结束,并触发上下文关闭
        System.exit(SpringApplication.exit(context, () -> code));
    }

    int execute(List<String> args) {
        if (args.isEmpty()) {
            return usage("missing command");
        }
        String command = args.get(0);
        String username = option(args, "--username");
        switch (command) {
            case "create-user":
                return createUser(username, option(args, "--role"));
            case "change-password":
                return changePassword(username);
            default:
                return usage("unknown command: " + command);
        }
    }

    private int createUser(String username, String role) {
        String problem = checkUsername(username);
        if (problem != null) {
            return fail(problem);
        }
        if (!"owner".equals(role) && !"member".equals(role)) {
            return fail("role must be owner or member");
        }
        if (users.findByUsername(username).isPresent()) {
            return fail("user already exists");
        }
        String password = readPassword();
        problem = checkPassword(password);
        if (problem != null) {
            return fail(problem);
        }
        try {
            users.create(username, encoder.encode(password), role);
        } catch (DuplicateKeyException e) {
            return fail("user already exists");
        }
        System.out.println("user created");
        return EXIT_OK;
    }

    private int changePassword(String username) {
        String problem = checkUsername(username);
        if (problem != null) {
            return fail(problem);
        }
        if (users.findByUsername(username).isEmpty()) {
            return fail("user does not exist");
        }
        String password = readPassword();
        problem = checkPassword(password);
        if (problem != null) {
            return fail(problem);
        }
        if (!users.updatePassword(username, encoder.encode(password))) {
            return fail("user does not exist");
        }
        System.out.println("password updated");
        return EXIT_OK;
    }

    private static String checkUsername(String username) {
        if (username == null) {
            return "--username is required";
        }
        return USERNAME.matcher(username).matches() ? null
                : "username must be 1-64 characters of letters, digits, '.', '_' or '-'";
    }

    private String checkPassword(String password) {
        if (password == null || password.isEmpty()) {
            return "no password provided";
        }
        if (password.length() < props.minPasswordLength()) {
            return "password must be at least " + props.minPasswordLength() + " characters";
        }
        if (password.length() > MAX_PASSWORD_LENGTH) {
            return "password must be at most " + MAX_PASSWORD_LENGTH + " characters";
        }
        return null;
    }

    /** 有终端时用不回显的提示并要求输入两次;否则读取标准输入的第一行。 */
    private static String readPassword() {
        Console console = System.console();
        if (console != null) {
            char[] first = console.readPassword("Password: ");
            char[] second = console.readPassword("Repeat password: ");
            if (first == null || second == null || !Arrays.equals(first, second)) {
                return null;
            }
            String password = new String(first);
            Arrays.fill(first, '\0');
            Arrays.fill(second, '\0');
            return password;
        }
        try {
            return new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)).readLine();
        } catch (IOException e) {
            return null;
        }
    }

    /** 支持 {@code --name value} 与 {@code --name=value}。 */
    private static String option(List<String> args, String name) {
        for (int i = 0; i < args.size(); i++) {
            String a = args.get(i);
            if (a.equals(name)) {
                return i + 1 < args.size() ? args.get(i + 1) : null;
            }
            if (a.startsWith(name + "=")) {
                return a.substring(name.length() + 1);
            }
        }
        return null;
    }

    private static int fail(String message) {
        System.err.println("error: " + message);
        return EXIT_FAILED;
    }

    private static int usage(String message) {
        System.err.println("error: " + message);
        System.err.println("usage: create-user --username <u> --role owner|member");
        System.err.println("       change-password --username <u>");
        System.err.println("The password is read from the prompt or from standard input.");
        return EXIT_USAGE;
    }
}
