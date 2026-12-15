"""Admit one PR check retry only for Maven Central throttling of verification tools."""
from pathlib import Path
import re
import sys


def throttled(log):
    """Require an explicit dependency failure for every failed Gradle task."""
    failed = re.findall(r"^> Task (:\S+) FAILED$", log, re.MULTILINE)
    problems = re.findall(r"^\* What went wrong:\n(.*?)(?=^\* Try:)", log, re.MULTILINE | re.DOTALL)
    if not failed or len(failed) != len(problems):
        return False
    for problem in problems:
        task = re.match(r"Execution failed for task '(:[^']+)'", problem)
        if not task or task[1] not in failed:
            return False
        failed.remove(task[1])
        if not re.search(r"^> Could not resolve all files for configuration ':[^']+:(detekt|ktlint|koverJvmAgent)'\.", problem, re.MULTILINE):
            return False
        if not re.search(r"> Could not (GET|HEAD) 'https://repo\.maven\.apache\.org/maven2/[^'\n]+'\.\n +> Received status code 429 ", problem):
            return False
        if re.search(r"Received status code (?!429 )", problem):
            return False
    return True


if __name__ == "__main__":
    sys.exit(0 if throttled(Path(sys.argv[1]).read_text(encoding="utf-8", errors="replace")) else 1)
