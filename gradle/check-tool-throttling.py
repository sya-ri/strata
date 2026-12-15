"""Admit one PR check retry only for Maven Central throttling of Gradle dependencies."""
from pathlib import Path
import re
import sys


def throttled(log):
    """Require an explicit dependency failure for every failed Gradle task."""
    failed = re.findall(r"^> Task (:\S+) FAILED$", log, re.MULTILINE)
    problems = re.findall(r"^\* What went wrong:\n(.*?)(?=^\* Try:)", log, re.MULTILINE | re.DOTALL)
    if not problems or re.search(r"^e: |^.* > .* FAILED$|^.*Lint error >", log, re.MULTILINE):
        return False
    for problem in problems:
        reads = re.findall(r"> Could not (?:GET|HEAD) '[^'\n]+'", problem)
        limited = re.findall(r"> Could not (?:GET|HEAD) 'https://repo\.maven\.apache\.org/maven2/[^'\n]+'\.(?: +|\n +> )Received status code 429\b", problem)
        if not reads or len(reads) != len(limited) or re.search(r"Received status code (?!429\b)|Could not (?:find |(?:POST|PUT|PATCH|DELETE) )|checksum.*differ", problem):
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
        if not re.search(r"^> Could not resolve all (?:files|artifacts) for configuration ':[^']+'\.", problem, re.MULTILINE):
            return False
    return True


if __name__ == "__main__":
    sys.exit(0 if throttled(Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace")) else 1)
