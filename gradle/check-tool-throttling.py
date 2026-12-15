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
        limited = re.findall(r"> Could not (?:GET|HEAD) 'https://repo\.maven\.apache\.org/maven2/[^'\n]+'\.\n +> Received status code 429 ", problem)
        if not reads or len(reads) != len(limited) or re.search(r"Received status code (?!429 )|Could not find ", problem):
            return False
    if not failed:
        return (len(problems) == 1 and problems[0].startswith("Error resolving plugin [")
                and "Could not resolve all artifacts for configuration 'classpath'." in problems[0]
                and not re.search(r"^> Task |^.* FAILED$", log, re.MULTILINE))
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
