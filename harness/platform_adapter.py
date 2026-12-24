"""Android platform facts for the common workflow gates (mobile-harness-engineering/harness/scripts).

The common gates own the workflow logic; this module owns what is Android-specific: source and
test paths, Gradle / AndroidJUnitRunner commands, JUnit result parsing, and the Kotlin source
checker. It is loaded by harness/scripts/lib/harness_platform.py in the common harness, which puts this
app's harness/scripts/ on sys.path (for kotlin_ast_checker).

Messages are part of the contract: the common contract tests assert them.
"""

import json
import re
import xml.etree.ElementTree as ET
from pathlib import Path

# The app's own names and routes: the one file to change for another app.
APP_CONFIG = json.loads(Path(__file__).with_name("app.json").read_text(encoding="utf-8"))

NAME = "android"
LANGUAGE = "Kotlin"
# Source checker in harness/scripts/ (journey, rendered-output, ime-boundary subcommands).
SOURCE_CHECKER = "kotlin_ast_checker.py"
UI_COMPARISON_SCRIPT = "compose-ui-comparison.py"
MAIN_SOURCE_DIR = "app/src/main"
TEST_SOURCE_DIR = "app/src/test"
ASSET_ROOTS = ["app/src/main/assets"]
ASSET_URL_PREFIX = "file:///android_asset/"
APP_PACKAGE = APP_CONFIG["app_package"]
APP_PACKAGE_PATH = APP_PACKAGE.replace(".", "/")
DESTINATIONS_FILE = f"app/src/main/java/{APP_PACKAGE_PATH}/navigation/Destinations.kt"
# Feature-owned paths (from the app root) -> journey destination; see lib/journey_impact.py.
JOURNEY_AREAS = APP_CONFIG["journey_areas"]

RUNNER = "harness/scripts/run-android-instrumented-tests.sh"
METHOD_NAME = re.compile(r"[A-Za-z_][A-Za-z0-9_]*")
_MODIFIERS = r"(?:(?:public|private|protected|internal|suspend|inline|operator|infix|override|final|open)\s+)*"
_FUN = re.compile(rf"^\s*{_MODIFIERS}fun\s+[A-Za-z_][A-Za-z0-9_]*\s*\(")
_GOLDEN = re.compile(r"(?:record|verify|compare|verifyAndRecord)Roborazzi")


def asset_candidates(relative_path):
    """Paths (relative to the app root) where a declared file:///android_asset/ path may live."""
    return [f"{root}/{relative_path}" for root in ASSET_ROOTS]


def _suite(test_file):
    return Path(test_file).stem


def _class_selected(command, suite):
    return re.search(rf"--class\s+[^\s]*{re.escape(suite)}(?:#[A-Za-z_][A-Za-z0-9_]*)?(?:\s|$)", command) is not None


# ---------------------------------------------------------------------------------------------
# Acceptance-test traceability (sliced lane: check-acceptance-test-traceability.sh)
# ---------------------------------------------------------------------------------------------
ACCEPTANCE_TARGET_EXAMPLE = "app/src/test/.../ClassTest.kt#method"


def acceptance_target_error(test_id, test_file):
    if not re.fullmatch(r"app/src/(?:test|androidTest)/.*\.kt", test_file):
        return f"{test_id} test file must be under app/src/test/ or app/src/androidTest/"
    return None


def acceptance_command_error(test_id, test_file, test_method, command):
    suite = _suite(test_file)
    if test_file.startswith("app/src/androidTest/"):
        if RUNNER not in command:
            return f"{test_id} instrumented test command must use the direct AndroidJUnitRunner wrapper"
        if not _class_selected(command, suite):
            return f"{test_id} exact command does not target instrumented suite {suite}"
        return None
    if not re.search(r"(?:^|\s)(?:\./)?gradlew(?:\s|$)", command):
        return f"{test_id} exact command must execute Gradle through ./gradlew"
    if _GOLDEN.search(command):
        return (f"{test_id} runs a Roborazzi golden task; visual approval is the ui-verification "
                "conformance review, not a pixel gate")
    if not re.search(r"(?:^|\s)(?:testDebugUnitTest|test[A-Za-z0-9]*UnitTest)(?:\s|$)", command):
        return f"{test_id} exact command must execute a supported JVM test task"
    if "--tests" not in command:
        return f"{test_id} JVM test command must use --tests for suite scoping"
    if suite not in command:
        return f"{test_id} exact command does not target JVM suite {suite}"
    return None


def acceptance_evidence_matches(test_file, test_method, command):
    suite = _suite(test_file)
    if test_file.startswith("app/src/androidTest/"):
        return RUNNER in command and _class_selected(command, suite)
    return "--tests" in command and suite in command


def _method_line(lines, method):
    pattern = re.compile(rf"^\s*{_MODIFIERS}fun\s+{re.escape(method)}\s*\(")
    return next((index for index, line in enumerate(lines) if pattern.search(line)), None)


def test_method_source_error(root, test_id, test_file, test_method):
    """The declared method exists and carries a JUnit test annotation within the 8 lines above it."""
    lines = (Path(root) / test_file).read_text(encoding="utf-8").splitlines()
    index = _method_line(lines, test_method)
    if index is None:
        return f"{test_id} declared test method is missing: {test_file}#{test_method}"
    context = "\n".join(lines[max(0, index - 8):index + 1])
    if not re.search(r"@(?:Test|org\.junit\.Test|ParameterizedTest|TestFactory|TestTemplate)", context):
        return f"{test_id} declared method is not annotated as a Kotlin/JUnit test: {test_file}#{test_method}"
    return None


def test_method_source(root, test_file, test_method):
    """Source of the method, up to the next function declaration."""
    lines = (Path(root) / test_file).read_text(encoding="utf-8").splitlines()
    index = _method_line(lines, test_method)
    if index is None:
        return ""
    body = [lines[index]]
    for line in lines[index + 1:]:
        if _FUN.search(line):
            break
        body.append(line)
    return "\n".join(body)


# ---------------------------------------------------------------------------------------------
# Bug-fix (single lane) acceptance traceability (check-single-lane-traceability.py)
# ---------------------------------------------------------------------------------------------
# Android bug-fix rows also pass the rendered-output (span-style) contract.
SINGLE_LANE_RENDERED_OUTPUT = True


def single_lane_target(test_id, filename, method):
    if not re.fullmatch(r"app/src/(?:test|androidTest)/[\w/]+\.kt", filename) or not re.fullmatch(r"[A-Za-z_]\w*", method):
        return f"{test_id} has invalid test target"
    return None


def single_lane_command_error(test_id, filename, method, command):
    suite = _suite(filename)
    if "androidTest" in filename:
        if RUNNER not in command or not re.search(rf"--class\s+[^\s`]*{re.escape(suite)}(?:#{method})?(?:[\s`]|$)", command):
            return f"{test_id} must use a suite-scoped instrumented runner"
    elif not re.search(r"(?:^|\s)(?:\./)?gradlew\s", command) or "--tests" not in command or suite not in command \
            or not re.search(r"test\w*UnitTest", command):
        return f"{test_id} must use a suite-scoped Gradle unit test"
    if _GOLDEN.search(command):
        return f"{test_id} runs a Roborazzi golden task"
    return None


def single_lane_method_body(root, test_id, filename, method):
    """(error, body): the annotated test method and its body up to the next function."""
    source = (Path(root) / filename).read_text()
    match = re.search(rf"(?m)^\s*(?:(?:public|private|internal|suspend)\s+)*fun\s+{re.escape(method)}\s*\(", source)
    preceding = source[:match.start()].splitlines()[-8:] if match else []
    if not match or not re.search(r"@(?:Test|ParameterizedTest|TestFactory|TestTemplate)\b", "\n".join(preceding)):
        return f"{test_id} declared test method is missing or unannotated", ""
    body = source[match.end():]
    body = re.split(r"\n\s*(?:public |private |internal )?fun\s+\w+\s*\(", body, maxsplit=1)[0]
    return None, body


def single_lane_evidence_scoped(test_id, filename, method, executed):
    suite = _suite(filename)
    if suite not in executed or ("--tests" not in executed and "--class" not in executed):
        return f"{test_id} evidence command is not scoped to {suite}"
    return None


def single_lane_result_error(root, test_id, filename, method, entry):
    suite = _suite(filename)
    report = Path(entry.get("junit_xml", ""))
    if report.is_absolute() or ".." in report.parts:
        return f"{test_id} has invalid JUnit report path"
    try:
        tree = ET.parse(Path(root) / report)
        cases = [case for case in tree.iter("testcase")
                 if case.get("name") == method and case.get("classname", "").split(".")[-1] == suite]
    except (OSError, ET.ParseError, ValueError):
        return f"{test_id} JUnit report is missing or invalid"
    if len(cases) != 1 or any(cases[0].find(name) is not None for name in ("failure", "error", "skipped")):
        return f"{test_id} has no passing JUnit test case"
    return None


# ---------------------------------------------------------------------------------------------
# Stage artifacts (check-stage-artifacts.sh)
# ---------------------------------------------------------------------------------------------
IME_PRODUCTION_ENTRY = "Production activity"


def reproduction_file_error(reproduction_file):
    if reproduction_file.endswith("RoborazziTest.kt") and \
            not re.fullmatch(r"app/src/test/java/.+/roborazzi/[^/]+RoborazziTest\.kt", reproduction_file):
        return f"Roborazzi reproduction tests must live under app/src/test/java/<package>/roborazzi/: {reproduction_file}"
    return None


# ---------------------------------------------------------------------------------------------
# Platform evidence (check-platform-evidence.sh) and journey planning
# ---------------------------------------------------------------------------------------------
REAL_BOUNDARY_TEST_FILE_PATTERN = r"app/src/androidTest/[A-Za-z0-9_./-]+\.kt"
# (grep flags, pattern, failure message with {test_id}) applied to the test's acceptance row
# (test-plan.md, or the summary.md slice Tests table of a sliced plan).
REAL_BOUNDARY_ROW_RULES = [
    ("-Eiq", r"instrumented|androidTest|android test", "real platform test {test_id} must be instrumented"),
    ("-Fq", RUNNER, "real platform test {test_id} must use the direct AndroidJUnitRunner wrapper"),
]
# jq regex the successful evidence command must match.
REAL_BOUNDARY_EVIDENCE_PATTERN = r"harness/scripts/run-android-instrumented-tests\.sh"


def real_boundary_rules():
    return ["\t".join(rule) for rule in REAL_BOUNDARY_ROW_RULES]


def real_boundary_test_file_error(test_file):
    if not test_file.startswith("app/src/androidTest/"):
        return f"real platform test file must be under app/src/androidTest: {test_file}"
    return None


def journey_test_file_error(feature_id, test_file):
    if not re.fullmatch(r"app/src/androidTest/.*\.kt", test_file):
        return f"{feature_id} production journey test file must be under app/src/androidTest/: {test_file}"
    if not test_file.endswith("Test.kt"):
        return f"{feature_id} production journey test file must end in Test.kt: {test_file}"
    return None


# ---------------------------------------------------------------------------------------------
# Journey registry (check-journey-registry.sh)
# ---------------------------------------------------------------------------------------------
JOURNEY_SELECTOR_KEY = "gradle_selector"
JOURNEY_TEST_SUFFIX = "Test.kt"


def journey_registry_entry_errors(entry_desc, test_file, test_content, method, selector):
    """Violations for one registry entry whose test file exists (method and selector checks)."""
    violations = []
    if method and not re.search(rf"fun\s+{re.escape(method)}\s*\(", test_content):
        violations.append(f"{entry_desc}: test_method '{method}' not found in {test_file}")
    if selector:
        if "#" not in selector:
            violations.append(f"{entry_desc}: gradle_selector '{selector}' must be in format <Class>#<method>")
        else:
            cls_part, meth_part = selector.split("#", 1)
            if method and meth_part != method:
                violations.append(f"{entry_desc}: gradle_selector method '{meth_part}' does not match test_method '{method}'")
            simple_class = cls_part.split(".")[-1]
            declared = re.search(rf"\b(?:class|object)\s+{re.escape(simple_class)}\b", test_content)
            if simple_class not in test_file and not declared:
                violations.append(f"{entry_desc}: gradle_selector class '{simple_class}' "
                                  f"does not match file name or declaration in '{test_file}'")
    return violations


def journey_destinations(content):
    return sorted(set(re.findall(r"(?:data\s+)?object\s+([A-Za-z0-9_]+)\s*:\s*Destinations", content)))


def _journey_runner(entry):
    test_file, selector = entry["test_file"], entry[JOURNEY_SELECTOR_KEY]
    if test_file.startswith("app/src/androidTest/"):
        return "run-android-instrumented-tests.sh", "instrumented", selector
    if test_file.startswith("app/src/test/"):
        class_method = selector.replace("#", ".", 1)
        if "RoborazziJourneyTest.kt" in Path(test_file).name:
            return "roborazziJourneyTest", "roborazzi", class_method
        return "testDebugUnitTest", "jvm", class_method
    raise ValueError(f"Unsupported journey test source set for '{entry.get('id')}': {test_file}")


def journey_commands(entries):
    """[(argv, [test methods])] grouped by source-set runner; argv runs from the project root."""
    grouped = {}
    for entry in entries:
        task, kind, selector = _journey_runner(entry)
        grouped.setdefault((task, kind), []).append((entry, selector))
    commands = []
    for (task, kind), group in grouped.items():
        selectors = [selector for _, selector in group]
        if kind == "instrumented":
            cmd = ["bash", RUNNER]
            for selector in selectors:
                cmd.extend(["--class", selector])
        elif kind == "roborazzi":
            cmd = ["./gradlew", task, f"-ProborazziJourneyFilter={','.join(selectors)}"]
        else:
            cmd = ["./gradlew", task]
            for selector in selectors:
                cmd.extend(["--tests", selector])
        commands.append((cmd, [entry["test_method"] for entry, _ in group]))
    return commands


def _fresh_result_methods(project_root, start_ns):
    methods = set()
    for result_root in (project_root / ".qa-artifacts" / "android-instrumented",
                        project_root / "app" / "build" / "test-results" / "testDebugUnitTest"):
        if not result_root.is_dir():
            continue
        for result_file in result_root.rglob("TEST-*.xml"):
            try:
                if result_file.stat().st_mtime_ns < start_ns:
                    continue
                root = ET.parse(result_file).getroot()
            except (OSError, ET.ParseError):
                continue
            methods.update(case.attrib["name"] for case in root.iter("testcase") if case.attrib.get("name"))
    return methods


def journey_runner_label(cmd):
    return cmd[1]


def journey_methods_executed(project_root, start_ns, output, expected_methods):
    """Registered methods the run did not execute (fresh JUnit results, else the runner output)."""
    found = _fresh_result_methods(Path(project_root), start_ns)
    if found:
        return [method for method in expected_methods if method not in found]
    return [method for method in expected_methods
            if not re.search(rf"(?:#|\.|Test case '\S+\.){re.escape(method)}(?:\b|\(\))", output)]


# ---------------------------------------------------------------------------------------------
# Tests found by the tags in their comments (lib/test_tags.py)
# ---------------------------------------------------------------------------------------------
class TEST_TAGS:
    ROOTS = ["app/src/test", "app/src/testDebug", "app/src/androidTest"]
    SUFFIX = ".kt"
    CLASS = re.compile(r"^([ \t]*)(?:(?:internal|private|public|abstract|open|final)\s+)*class\s+(\w+)")
    FUNCTION = re.compile(rf"^([ \t]*)(?:@[\w.]+(?:\([^)]*\))?\s+)*{_MODIFIERS}fun\s+(`[^`]+`|\w+)\s*\(")
    RESULT_KINDS = "JUnit XML (app/build/test-results and the instrumented runner's output)"
    # The shipped Activity an IME boundary test launches.
    PRODUCTION_ENTRY = "MainActivity"

    @staticmethod
    def is_test(declaration, method):
        return re.search(r"@(?:org\.junit\.)?(?:Test|ParameterizedTest|TestFactory|TestTemplate)\b", declaration) is not None

    @staticmethod
    def is_ui_test(path):
        return path.startswith("app/src/androidTest/")

    @staticmethod
    def is_review_capture(path):
        return "/roborazzi/" in path and path.endswith("ReviewCaptureTest.kt")

    @staticmethod
    def preview_target(project_root, state_id):
        return []

    @staticmethod
    def key(test):
        return f"{test.package}.{test.cls}#{test.method}" if test.package else f"{test.cls}#{test.method}"

    @staticmethod
    def command(test):
        if TEST_TAGS.is_ui_test(test.path):
            return f"bash {RUNNER} --class {TEST_TAGS.key(test)}"
        return f'./gradlew testDebugUnitTest --tests "{TEST_TAGS.key(test).split("#")[0]}"'

    @staticmethod
    def results(folder):
        found = []
        for path in sorted(Path(folder).rglob("*.xml")):
            for case in ET.parse(path).getroot().iter("testcase"):
                failed = any(case.find(tag) is not None for tag in ("failure", "error", "skipped"))
                found.append((f'{case.get("classname", "")}#{case.get("name", "").split("[")[0]}', not failed))
        return found


# ---------------------------------------------------------------------------------------------
# Quick change (check-quick-change.sh)
# ---------------------------------------------------------------------------------------------
class QUICK_CHANGE:
    PROD_SOURCE = re.compile(r"(^|/)src/main/.*\.kt$")
    ALLOWED = [PROD_SOURCE, re.compile(r"(^|/)src/test/")]
    STRINGS = re.compile(r"(^|/)src/main/res/values(-[\w-]+)?/strings\.xml$")
    EXTRA_ALLOWED = {
        "behavior": [STRINGS],
        "screen": [STRINGS],
        "appearance": [STRINGS, re.compile(r"(^|/)src/main/res/(drawable[\w-]*|font)/[^/]+$")],
    }
    APPEARANCE_FORBIDDEN = re.compile(r"ViewModel|UiState|Mapper|UseCase|/data/|/domain/|/navigation/")
    CONTRACT_PATH = re.compile(r"(^|/)dto/|Dto\.kt$")
    CONTRACT_CODE = re.compile(r"@Entity\b|@Dao\b|@Database\b|\bMigration\(|retrofit2\.http|\bNavHost\(")
    SCOPE = "src/main Kotlin{extra}, src/test"
    EXTRA_LABELS = {"behavior": ", strings.xml", "screen": ", strings.xml",
                    "appearance": ", strings.xml, drawables, fonts",
                    "config": ", build.gradle.kts versions, gradle.properties, gradle-wrapper.properties"}
    # config kind: dependency/plugin version bumps and changes to existing values only. Each changed line must
    # match one pattern of its file; the gate requires the same `key`s (coordinates, plugin ids, property
    # names) before and after, so a new dependency, plugin, or property is out of scope.
    _DEPENDENCY_LINE = re.compile(
        r'^\s*(?:implementation|api|ksp|kapt|compileOnly|runtimeOnly|testImplementation|androidTestImplementation|'
        r'debugImplementation|kspTest|kspAndroidTest|coreLibraryDesugaring)\(\s*(?:platform\()?'
        r'"(?P<key>[^":]+:[^":]+):[^"]+"\)?\s*\)\s*$')
    _PLUGIN_LINE = re.compile(r'^\s*id\("(?P<key>[^"]+)"\)\s+version\s+"[^"]+"(?:\s+apply\s+false)?\s*$')
    _APP_VERSION_LINE = re.compile(r'^\s*(?P<key>versionCode|versionName)\s*=\s*\S+\s*$')
    _PROPERTY_LINE = re.compile(r'^(?P<key>[\w.\-]+)\s*=.*$')
    CONFIG_FILES = [
        (re.compile(r"^(?:app/)?build\.gradle\.kts$"), [_DEPENDENCY_LINE, _PLUGIN_LINE, _APP_VERSION_LINE]),
        (re.compile(r"^gradle\.properties$|^gradle/wrapper/gradle-wrapper\.properties$"), [_PROPERTY_LINE]),
    ]
    # screen kind (a low-risk new screen): an existing NavHost may gain one destination; the change may not
    # add a host, change the start destination, or add a deep link (counted against the base); root/auth routing stays out.
    SCREEN_NAV_CODE = re.compile(r"\bNavHost\(")
    SCREEN_FORBIDDEN_ADDED = re.compile(r"\bNavHost\(|\bstartDestination\s*=\s*[^,)\n]+|\bnavDeepLink\b|\bdeepLinks\b")
    SCREEN_ROOT_NAV = re.compile(r"(^|/)MainActivity\.kt$|/ui/navigation/AppScreen\.kt$")
    SCREEN_NEW_FILE_FORBIDDEN = re.compile(r"/data/|/di/")
    APPEARANCE_PATH_MESSAGE = ("an appearance change edits ui/ Composables only (no ViewModel, UiState, mapper, "
                               "use case, data, domain, or navigation file)")
    NEW_APPEARANCE_FILE = "new file; an appearance change edits existing Composable files only"
    NOT_UI_FILE = "not a Composable file; an appearance change edits ui/ Composables only"
    CONTAINS_UI = "contains @Composable; only a behavior or appearance quick change may edit existing screens"
    NEW_UI_FILE = ("new @Composable file; quick change edits existing screens only "
                   "(a low-risk new screen uses the screen kind; new components use harness-planning)")
    CONTRACT_CODE_SCOPE = "schema/DAO/migration/API changes are outside quick-change scope"
    STRUCTURAL_TEST = "structural semantics test"

    @staticmethod
    def appearance_path_ok(path):
        return not QUICK_CHANGE.APPEARANCE_FORBIDDEN.search(path) and "/ui/" in path

    @staticmethod
    def is_theme(path):
        return "/ui/theme/" in path

    @staticmethod
    def is_ui_source(source):
        return "@Composable" in source


# ---------------------------------------------------------------------------------------------
# Rule triggers (.agents/project-rules.yml; read by the common lib/rule_triggers.py)
# ---------------------------------------------------------------------------------------------
# trigger -> [(path, content)]: content is a pattern, a function, or None for the whole file. Fires when the
# matches differ before and after.
_KT = re.compile(r"^app/src/main/.*\.kt$")
_MANIFEST = re.compile(r"^app/src/main/AndroidManifest\.xml$")
RULE_TRIGGERS = {
    "ui_view_change": [
        (re.compile(r"^app/src/main/.*/ui/(?!.*(?:/viewmodel/|/navigation/)).*\.kt$"), None),
        (re.compile(r"^app/src/main/res/(?:drawable|font|color)[\w-]*/|^app/src/main/res/values[\w-]*/(?:colors|themes|styles|dimens)\.xml$"), None),
    ],
    "string_resource_change": [
        (re.compile(r"^app/src/main/res/values[\w-]*/strings\.xml$"), None),
        (_KT, re.compile(r"\bR\.(?:string|plurals)\.\w+")),
    ],
    # The app routes with the AppScreen and AppTab enums and by placing a ...Screen composable, so a newly placed screen
    # is a destination; the Navigation Compose calls cover a later NavHost.
    "route_change": [
        (re.compile(r"^app/src/main/.*/navigation/.*\.kt$"), None),
        (_KT, re.compile(r"\benum\s+class\s+App(?:Screen|Tab)\b[^}]*\}|\b(?:NavHost|composable|navDeepLink|BackHandler)\s*\(|"
                         r"\.(?:navigate|popBackStack)\s*\(|\bstartDestination\s*=\s*[^,)\n]+|(?<!fun )\b[A-Z]\w*Screen\(")),
    ],
    "network_layer_change": [
        (_KT, re.compile(r"@(?:GET|POST|PUT|PATCH|DELETE|HTTP)\([^)]*\)|@(?:Query|Path|Body|Field|Part)\b(?:\([^)]*\))?\s*\w+\s*:\s*[\w<>?]+|"
                         r"\b(?:OkHttpClient|Retrofit)\.Builder\(|\.(?:addInterceptor|authenticator|\w+Timeout)\([^)]*\)")),
    ],
    "dto_change": [(_KT, re.compile(r"\bclass\s+\w*Dto\s*\([^)]*\)"))],
    "persistence_change": [
        (_KT, re.compile(r"@(?:Entity|Dao|Database|Insert|Update|Delete|Upsert|ColumnInfo|PrimaryKey)\b(?:\([^)]*\))?|@Query\(\s*\"\s*"
                         r"(?:SELECT|INSERT|UPDATE|DELETE)[^)]*\)|\bMigration\([^)]*\)|\bgetSharedPreferences\([^)]*\)|\bDataStore\b")),
    ],
    "logging_change": [(_KT, re.compile(r"\b(?:Log|Timber)\.(?:v|d|i|w|e|wtf)\([^\"\n]*(?:\"[^\"\n]*\")?"))],
    "analytics_change": [(_KT, re.compile(r"\b\w*[aA]nalytics\w*\.\w+\(|\blogEvent\("))],
    "authentication_change": [
        (re.compile(r"^app/src/main/.*/(?:data|domain)/auth/.*\.kt$"), None),
        (_KT, re.compile(r"\b(?:WebAuthProvider|CredentialsManager|AuthenticationAPIClient|BiometricPrompt)\b")),
    ],
    "credential_storage_change": [
        (re.compile(r"^app/src/main/.*/data/auth/local/.*\.kt$"), None),
        (_KT, re.compile(r"\b(?:KeyStore|EncryptedSharedPreferences|MasterKey|KeyGenParameterSpec)\b|\bCipher\.getInstance\([^)]*\)")),
    ],
    "webview_change": [(_KT, re.compile(r"\bWebView\b|\baddJavascriptInterface\b|\bloadDataWithBaseURL\b|\bjavaScriptEnabled\s*=\s*\w+"))],
    "permission_change": [
        (_MANIFEST, re.compile(r"<uses-permission\b[^>]*>")),
        (_KT, re.compile(r"\bManifest\.permission\.\w+|\bRequest(?:Multiple)?Permissions?\(")),
    ],
    "exported_component_change": [
        (_MANIFEST, re.compile(r"<(?:activity|service|receiver|provider|data|action)\b[^>]*>|android:allowBackup=\"\w+\"")),
        (re.compile(r"^app/src/main/res/xml/(?:backup_rules|data_extraction_rules|file_paths)\.xml$"), None),
    ],
    "transport_security_change": [
        (_MANIFEST, re.compile(r"android:(?:usesCleartextTraffic|networkSecurityConfig)=\"[^\"]*\"")),
        (re.compile(r"^app/src/main/res/xml/network_security_config\.xml$"), None),
        (_KT, re.compile(r"\b(?:CertificatePinner|hostnameVerifier|sslSocketFactory|X509TrustManager)\b")),
    ],
    "ai_model_change": [(_KT, re.compile(r"\bcom\.google\.(?:ai|mlkit\.genai)[\w.]*|\bGenerativeModel\b"))],
}


# ---------------------------------------------------------------------------------------------
# API client (check-api-contract.py)
# ---------------------------------------------------------------------------------------------
def api_client_model(app_root):
    """The app's API calls and DTOs, as lib/openapi_contract.py describes them."""
    import kotlin_api_client
    return kotlin_api_client.api_client_model(Path(app_root))


# ---------------------------------------------------------------------------------------------
# UI contract (check-ui-contract.py)
# ---------------------------------------------------------------------------------------------
class UI_CONTRACT:
    DESCRIPTION = "the Pen frame's dp size and density, structural check on the semantics tree"
    REGISTRY_HEADING = "Component Registry"
    REGISTRY_COLUMNS = ["Component", "Pen component", "Composable", "Required testTag", "Wraps Material"]
    REGISTRY_VIEW_COLUMN = "Composable"
    VIEW_SUFFIX = ".kt"
    INSTRUMENTED_TARGET = re.compile(r"app/src/androidTest/[A-Za-z0-9_./]+Test\.kt#[A-Za-z_][A-Za-z0-9_]*$")
    # `testDebug` holds JVM tests that need the debug-only Compose test manifest (release cannot run them).
    UNIT_TARGET = re.compile(r"app/src/test(?:Debug)?/java/[A-Za-z0-9_./]+Test\.kt#[A-Za-z_][A-Za-z0-9_]*$")
    REVIEW_TARGET = re.compile(
        r"app/src/test/java/[A-Za-z0-9_./]+/roborazzi/[A-Za-z0-9_]+ReviewCaptureTest\.kt#[A-Za-z_][A-Za-z0-9_]*$")
    IME_TARGET_MESSAGE = "IME {column} requires an instrumented Test.kt#method target"
    IME_ENTRY_MESSAGE = "IME Production activity must name the shipped Activity"
    IME_MISSING_RESULT = "missing IME result XML: {ref}; runtime is Blocked"

    @staticmethod
    def ime_command_error(item):
        command = item["Command"]
        if RUNNER not in command or "--class" not in command:
            return "IME Command must select the instrumented boundary class"
        return None

    @staticmethod
    def ime_result_present(path):
        return path.is_file()

    @staticmethod
    def ime_result_error(project_root, item, result_path):
        """Each Open/Dismiss test is selected by the command and passed in the JUnit result XML."""
        from kotlin_ast_checker import KotlinFile
        try:
            result = ET.parse(result_path).getroot()
        except ET.ParseError as error:
            return f"invalid IME result XML: {error}"
        command = item["Command"]
        for column in ("Open test", "Dismiss test"):
            file, method = item[column].split("#")
            class_name = Path(file).stem
            package = KotlinFile(Path(project_root) / file).package_name
            qualified_class = f"{package}.{class_name}" if package else class_name
            selections = [value.rstrip("`.,;") for value in re.findall(r"--class\s+([^\s]+)", command)]
            if f"{qualified_class}#{method}" not in selections:
                return f"IME Command does not select {qualified_class}#{method}"
            cases = [case for case in result.iter("testcase")
                     if case.get("name", "").split("[")[0] == method and case.get("classname", "") == qualified_class]
            if not cases or any(any(case.find(tag) is not None for tag in ("failure", "error", "skipped")) for case in cases):
                return f"IME runtime {class_name}#{method} did not pass with a non-zero executed count"
        return None

    @staticmethod
    def review_target_error(stage, review, command):
        if not UI_CONTRACT.REVIEW_TARGET.fullmatch(review):
            return f"UI state {stage} review capture must be app/src/test/java/<package>/roborazzi/<Feature>ReviewCaptureTest.kt#<method>"
        if not re.search(r"(?:^|\s)-Proborazzi\.test\.record=true(?:\s|$)", command.replace("`", "")):
            return f"UI state {stage} review capture command must enable -Proborazzi.test.record=true"
        return None

    @staticmethod
    def structural_target_error(stage, structural):
        if not (UI_CONTRACT.UNIT_TARGET.fullmatch(structural) or UI_CONTRACT.INSTRUMENTED_TARGET.fullmatch(structural)):
            return f"UI state {stage} structural check must be a JVM or instrumented Test.kt#method target"
        return None

    @staticmethod
    def target_command_error(stage, target, command):
        test_class = Path(target.split("#")[0]).stem
        if test_class not in command:
            return f"UI state {stage} command must run {test_class}"
        return None

    @staticmethod
    def structural_runner_error(stage, structural, command):
        if UI_CONTRACT.INSTRUMENTED_TARGET.fullmatch(structural) and RUNNER not in command:
            return f"UI state {stage} needs the direct AndroidJUnitRunner wrapper for its instrumented structural check"
        return None

    _FUNCTION_DEF = re.compile(
        r"^[ \t]*(?:@[A-Za-z0-9_.]+(?:\([^)]*\))?[ \t]*)*(?:(?:private|internal|public|override|suspend)[ \t]+)*"
        r"fun[ \t]+(?:[A-Za-z0-9_<>]+\.)?([A-Za-z_][A-Za-z0-9_]*)[ \t]*\(", re.M)
    _CALL = re.compile(r"\b([A-Za-z_][A-Za-z0-9_]*)[ \t]*\(")
    _SCREEN_NAME = re.compile(r"(?:Screen|ScreenContent)$")
    _OVERLAY_STATE = re.compile(r"bottom[ -]*sheet|modal|dialog|popup|snackbar", re.I)
    _SCRIM_STATE = re.compile(r"bottom[ -]*sheet|modal|dialog", re.I)
    _INSET_APPLIED = re.compile(r"contentWindowInsets|statusBarsPadding|systemBarsPadding|windowInsetsPadding|WindowInsets\(")
    _STATUS_BAR_CHROME = re.compile(r"status[ _]?bar", re.I)
    _SCRIM_CHROME = re.compile(r"scrim", re.I)

    @staticmethod
    def _function_bodies(text):
        """Map each function name to its source text, up to the next function declaration."""
        matches = list(UI_CONTRACT._FUNCTION_DEF.finditer(text))
        bodies = {}
        for index, match in enumerate(matches):
            end = matches[index + 1].start() if index + 1 < len(matches) else len(text)
            bodies.setdefault(match.group(1), text[match.start():end])
        return bodies

    @staticmethod
    def _source_functions(project_root, relative):
        bodies = {}
        for path in sorted((project_root / relative).rglob("*.kt")):
            for name, body in UI_CONTRACT._function_bodies(path.read_text(encoding="utf-8")).items():
                bodies.setdefault(name, body)
        return bodies

    @staticmethod
    def screen_frame_capture_error(project_root, review_target, state_id, state_controls):
        """A screen-frame design is a whole screen: its capture must render a production screen.

        Applies only when the review file declares the target method, so placeholder files keep the
        existing existence check. Padding a component to the viewport is not a screen.
        """
        project_root = Path(project_root)
        path, _, method = review_target.partition("#")
        bodies = UI_CONTRACT._function_bodies((project_root / path).read_text(encoding="utf-8"))
        if method not in bodies:
            return None
        main_screens = {name for name in UI_CONTRACT._source_functions(project_root, MAIN_SOURCE_DIR)
                        if UI_CONTRACT._SCREEN_NAME.search(name)}
        # A helper declared in the capture's own file wins over a same-named one in another test file.
        helpers = {**UI_CONTRACT._source_functions(project_root, TEST_SOURCE_DIR), **bodies}
        pending, seen, reached, text = [bodies[method]], {method}, False, ""
        while pending:
            body = pending.pop()
            text += body
            for name in UI_CONTRACT._CALL.findall(body):
                if name in main_screens:
                    reached = True
                elif name in helpers and name not in seen:
                    seen.add(name)
                    pending.append(helpers[name])
        if not reached:
            return (f"UI state {state_id} is a screen-frame, but its review capture {method} renders no production screen "
                    "(a *Screen or *ScreenContent function from app/src/main, directly or through a test frame helper); "
                    "a padded component is not a screen")
        if UI_CONTRACT._OVERLAY_STATE.search(state_controls) and "captureScreenRoboImage" not in text:
            return (f"UI state {state_id} shows a sheet or dialog, so its review capture must use captureScreenRoboImage "
                    "to include every window")
        if not UI_CONTRACT._INSET_APPLIED.search(text):
            return (f"UI state {state_id} review capture applies no system-bar inset (contentWindowInsets, "
                    "statusBarsPadding, systemBarsPadding or windowInsetsPadding); the app draws edge to edge, so the "
                    "frame must give the screen the status bar inset the way production does")
        if not UI_CONTRACT._STATUS_BAR_CHROME.search(text):
            return (f"UI state {state_id} review capture draws no status bar; a design frame includes the system "
                    "status bar, so the capture frame must render review-only status bar chrome")
        if UI_CONTRACT._SCRIM_STATE.search(state_controls) and not UI_CONTRACT._SCRIM_CHROME.search(text):
            return (f"UI state {state_id} shows a dialog or sheet, so its review capture frame must draw the dim "
                    "scrim behind it (Robolectric does not render window dimming)")
        return None
