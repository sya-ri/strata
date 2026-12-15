#!/usr/bin/env python3
"""Validate every generated IDEA module before the shell checks its source paths."""

import pathlib
import sys
import xml.etree.ElementTree as ET


def module_sources(iml, canonical_ownership):
    """Yield the exact source kind and URL for each folder in one module."""
    def fail(message):
        print(f"The generated IDEA module is invalid: {iml}: {message}", file=sys.stderr)
        raise SystemExit(1)


    try:
        xml_bytes = iml.read_bytes()
    except OSError as error:
        fail(f"unable to read UTF-8 XML: {error}")
    try:
        xml_text = xml_bytes.decode("utf-8-sig")
    except UnicodeDecodeError as error:
        fail(f"not valid UTF-8: {error}")
    if "\x00" in xml_text:
        fail("not valid UTF-8 XML: contains a NUL byte")
    expected_declaration = '<?xml version="1.0" encoding="UTF-8"?>'
    if not xml_text.startswith(expected_declaration):
        fail("XML declaration must be exactly version 1.0 with UTF-8 encoding")
    if "<!DOCTYPE" in xml_text:
        fail("DOCTYPE declarations are not allowed")
    try:
        root = ET.fromstring(xml_text)
    except ET.ParseError as error:
        fail(f"not well-formed XML: {error}")


    def element_identity(tag):
        if not isinstance(tag, str):
            return False, None
        if tag.startswith("{") and "}" in tag:
            return True, tag.split("}", 1)[1]
        return False, tag


    qualified_root, root_name = element_identity(root.tag)
    if qualified_root or root_name != "module":
        fail("the root element must be an exact unqualified module")

    relevant_elements = []
    for element in root.iter():
        qualified, element_name = element_identity(element.tag)
        if element_name not in ("content", "sourceFolder"):
            continue
        if qualified:
            fail(f"qualified {element_name} elements are not allowed")
        relevant_elements.append((element_name, element))

    manager_components = [
        child
        for child in root
        if child.tag == "component"
        and child.attrib.get("name") == "NewModuleRootManager"
    ]
    if len(manager_components) != 1:
        fail(
            "expected exactly one direct unqualified "
            f"NewModuleRootManager component but found {len(manager_components)}"
        )

    content_elements = [
        child for child in manager_components[0] if child.tag == "content"
    ]

    if not content_elements or (not canonical_ownership and len(content_elements) != 1):
        fail(
            "expected exactly one direct unqualified content element under "
            f"NewModuleRootManager but found {len(content_elements)}"
        )

    source_folders = [
        child for content in content_elements for child in content if child.tag == "sourceFolder"
    ]
    allowed_relevant_elements = {
        *(id(content) for content in content_elements),
        *(id(source_folder) for source_folder in source_folders),
    }
    for element_name, element in relevant_elements:
        if id(element) not in allowed_relevant_elements:
            fail(
                f"{element_name} must be in the exact direct "
                "module/NewModuleRootManager/content/sourceFolder chain"
            )


    def validated_url(element_name, element):
        url = element.attrib.get("url")
        if url is None:
            fail(f"{element_name} is missing its exact url attribute")
        if "\\" in url:
            fail(f"{element_name} contains an unsupported backslash URL")
        if "%" in url:
            fail(f"{element_name} contains an unsupported percent-encoded URL")
        if any(ord(character) < 32 or 127 <= ord(character) <= 159 for character in url):
            fail(f"{element_name} URL contains a control character")
        return url


    content_attribute_names = set(content_elements[0].attrib)
    if content_attribute_names != {"url"}:
        fail(f"content must contain only its exact url attribute: {sorted(content_attribute_names)}")
    content_url = validated_url("content", content_elements[0])
    if content_url != "file://$MODULE_DIR$/":
        fail(f"content URL must be file://$MODULE_DIR$/: {content_url}")

    content_urls = []
    for content in content_elements:
        if set(content.attrib) != {"url"}:
            fail("content must contain only its exact url attribute")
        url = validated_url("content", content)
        content_urls.append(url)
        if content is not content_elements[0]:
            folders = list(content)
            if len(folders) != 1 or folders[0].tag != "sourceFolder" or validated_url("sourceFolder", folders[0]) != url:
                fail("additional content must own exactly its canonical compiler root")
    if len(content_urls) != len(set(content_urls)):
        fail("duplicate content roots are not allowed")

    for source_folder in source_folders:
        source_attribute_names = set(source_folder.attrib)
        if source_attribute_names not in ({"url", "type"}, {"url", "isTestSource"}):
            fail(
                "sourceFolder must contain only its exact url plus exactly one exact "
                f"type or isTestSource attribute: {sorted(source_attribute_names)}"
            )
        source_url = validated_url("sourceFolder", source_folder)
        has_type = "type" in source_folder.attrib
        has_is_test_source = "isTestSource" in source_folder.attrib
        if has_type == has_is_test_source:
            fail("sourceFolder must contain exactly one exact type or isTestSource attribute")
        if has_type:
            source_kind = source_folder.attrib["type"]
            if source_kind == "java-test-resource":
                source_type = "TestResource"
            elif source_kind == "java-resource":
                source_type = "Resource"
            else:
                fail(f"sourceFolder contains an unsupported type value: {source_kind}")
        else:
            test_source = source_folder.attrib["isTestSource"]
            if test_source == "true":
                source_type = "TestSource"
            elif test_source == "false":
                source_type = "Source"
            else:
                fail(f"sourceFolder contains an unsupported isTestSource value: {test_source}")
        yield source_type, source_url


def main():
    """Preserve the owning target and module on every UTF-8 row, including on Windows."""
    root = pathlib.Path(sys.argv[1])
    canonical_ownership = sys.argv[2] == "true"
    for line in sys.stdin.buffer:
        target = line.decode("utf-8").rstrip("\n")
        _, _, directory, filename = target.split("\t")
        for kind, url in module_sources(root / directory / filename, canonical_ownership):
            sys.stdout.buffer.write(f"{target}\t{kind}\t{url}\n".encode("utf-8"))


if __name__ == "__main__":
    main()
