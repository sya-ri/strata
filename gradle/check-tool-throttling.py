"""Classify bounded dependency retries for Gradle checks, model generation and release verification."""
import argparse
from pathlib import Path
import re
import sys


def maven_reads_only(problem):
    """Require every failed dependency read in this error to be a throttled Maven Central GET or HEAD."""
    reads = re.findall(r"Could not (?:GET|HEAD) '[^'\n]+'", problem)
    limited = re.findall(r"Could not (?:GET|HEAD) 'https://repo\.maven\.apache\.org/maven2/[^'\n]+'\.(?: +|\n +> )Received status code 429\b", problem)
    return bool(reads) and len(reads) == len(limited)


def interrupted_download(problem):
    """Match Loom's interrupted progress operation only for a content-addressed Minecraft distribution."""
    return bool(re.fullmatch(
        r"A problem occurred configuring project ':(?:runtime|integration):minecraft-fabric-[0-9.]+'\.\n"
        r"> Failed to setup Minecraft, net\.fabricmc\.loom\.util\.download\.DownloadException: Failed to download "
        r"https://piston-data\.mojang\.com/v1/objects/[a-f0-9]{40}/(?:client|server)\.jar after 3 attempts: "
        r"java\.lang\.IllegalStateException: This operation \(Download Minecraft jars - Download Minecraft jars\) has not been started\.",
        problem.strip()))


def interrupted_asset(task, problem):
    """Accept only Loom's progress failure for one content-addressed object in the matching client task."""
    match = re.fullmatch(
        r"Execution failed for task '(:integration:minecraft-fabric-[0-9]+(?:\.[0-9]+)+:downloadAssets)' "
        r"\(registered by plugin 'fabric-loom'\)\.\n"
        r"> net\.fabricmc\.loom\.util\.download\.DownloadException: Failed to download "
        r"https://resources\.download\.minecraft\.net/([a-f0-9]{2})/\2[a-f0-9]{38} after 3 attempts: "
        r"java\.lang\.IllegalStateException: This operation \(Download Assets - Download Assets\) has not been started\.",
        problem.strip())
    return match is not None and match[1] == task


def dependency_problems(log):
    """Ignore repeated stack-trace reads but reject incomplete diagnostics and conflicting failures."""
    if re.search(r"Received status code (?!429\b)|Could not find |Could not (?:POST|PUT|PATCH|DELETE) "
                 r"|(?:Assertion|Compilation)Error|Compilation error|Unresolved reference|checksum.*differ|signature.*invalid", log):
        return []
    problems = re.findall(r"^\* What went wrong:\n(.*?)(?=^\* Try:)", log, re.MULTILINE | re.DOTALL)
    if len(problems) != log.count("* What went wrong:"):
        return []
    return problems or [log]


def retryable_resolution(log):
    """Match setup failures before any product task starts, including release verification."""
    if re.search(r"(?m)^> Task (?!:build-logic:)|^e: |^Execution failed for task |^.* FAILED$|^BUILD SUCCESSFUL", log):
        return False
    problems = dependency_problems(log)
    return bool(problems) and (all(maven_reads_only(p) for p in problems)
                               or len(problems) == 1 and interrupted_download(problems[0]))


def task_resolution(problem):
    """Recognize a direct resolution failure or Kotlin's wrapped compiler classpath lookup."""
    details = problem.partition("\n")[2].rstrip()
    # Gradle groups dependency failures with the same cause under a final summary line.
    details = re.sub(r"\n> There (?:is 1 more failure with an identical cause|are [1-9]\d* more failures with identical causes)\.\Z", "", details)
    if "\n> " in details:
        return False
    if re.match(r"> Could not resolve all (?:files|artifacts) for configuration ':[^']+'\.", details):
        return True
    # A snapshot transform resolves the compiler before the Kotlin task starts compiling.
    return bool(re.match(
        r"> Could not isolate parameters (\S+) of artifact transform ClasspathEntrySnapshotTransform\n"
        r"   > Could not isolate value \1 of type ClasspathEntrySnapshotTransform\.Parameters\n"
        r"      > Could not resolve all files for configuration ':[^']+:kotlinBuildToolsApiClasspath'\.",
        details))


def throttled(log):
    """Require a matching dependency failure for every failed Gradle task."""
    failed = re.findall(r"^> Task (:\S+) FAILED$", log, re.MULTILINE)
    problems = dependency_problems(log)
    if not problems or re.search(r"^e: |^.* > .* FAILED$|^.*Lint error >|^BUILD SUCCESSFUL", log, re.MULTILINE):
        return False
    if len(problems) == 1 and interrupted_download(problems[0]):
        return retryable_resolution(log)
    if len(problems) == len(failed) == 1 and interrupted_asset(failed[0], problems[0]):
        return True
    if not all(maven_reads_only(problem) for problem in problems):
        return False
    if not failed:
        if len(problems) != 1 or re.search(r"^> Task (?!:build-logic:)|^.* FAILED$", log, re.MULTILINE):
            return False
        problem = problems[0]
        if problem.startswith("Error resolving plugin ["):
            return "Could not resolve all artifacts for configuration 'classpath'." in problem
        # Loom can resolve Kotlin metadata in a detached configuration before any product task starts.
        return bool(re.match(
            r"A problem occurred configuring project '(:runtime:minecraft-fabric-[0-9.]+)'\.\n"
            r"> Could not resolve all files for configuration '\1:detachedConfiguration[0-9]+'\.", problem))
    if len(failed) != len(problems):
        return False
    for problem in problems:
        task = re.match(r"Execution failed for task '(:[^']+)'", problem)
        if not task or task[1] not in failed:
            return False
        failed.remove(task[1])
        if not task_resolution(problem):
            return False
    return True


def retryable_check(log, event):
    """Only PR checks can repeat started tasks after a recognized transient dependency failure."""
    return retryable_resolution(log) or (event == "pull_request" and throttled(log))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--check-event")
    parser.add_argument("log", type=Path)
    args = parser.parse_args()
    log = args.log.read_text(encoding="utf-8", errors="replace")
    retry = throttled(log) if args.check_event is None else retryable_check(log, args.check_event)
    sys.exit(0 if retry else 1)
