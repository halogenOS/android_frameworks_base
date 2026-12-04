/*
 * SPDX-FileCopyrightText: The halogenOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.server.fontselection

import com.squareup.kotlinpoet.ClassName
import com.squareup.kotlinpoet.CodeBlock
import com.squareup.kotlinpoet.FileSpec
import com.squareup.kotlinpoet.FunSpec
import com.squareup.kotlinpoet.KModifier
import com.squareup.kotlinpoet.joinToCode
import java.io.File
import java.util.Locale
import javax.xml.XMLConstants
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.validation.SchemaFactory
import kotlin.system.exitProcess
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.NodeList
import org.xml.sax.ErrorHandler
import org.xml.sax.SAXParseException

private const val ALIAS_PREFIX = "config_fontFamilyAlias_"
private val KIND = ClassName("custom.graphics.fonts", "FontUseCase", "Kind")
private val STRING_RESOURCE = ClassName("com.android.internal", "R", "string")
private val FONT_USE_CASE_RESOURCES =
    ClassName("com.android.server.fontselection", "FontUseCaseResources")

/** A use case of the use case list: its kind and the `android` string resources it owns. */
private data class UseCaseEntry(
    val kind: String,
    val label: String,
    val defaultFontPackage: String,
    val overlayStrings: List<String>,
)

private sealed interface UseCaseListProblem {
    data class AliasInNoUseCase(val alias: String) : UseCaseListProblem

    data class AliasNotDeclared(val alias: String) : UseCaseListProblem

    data class ListedTwice(val name: String) : UseCaseListProblem
}

/** The places where a parsed file breaks its schema, collected so that each is reported. */
private class SchemaViolations : ErrorHandler {
    val found = mutableListOf<SAXParseException>()

    override fun warning(exception: SAXParseException) {
        found += exception
    }

    override fun error(exception: SAXParseException) {
        found += exception
    }

    override fun fatalError(exception: SAXParseException) = throw exception
}

/**
 * Reads the use case list and the string java-symbols of the framework, checks that the list
 * follows its schema and that every font family alias declared there sits in exactly one use case,
 * and writes the Kotlin table of the resources of each use case. Arguments: the schema of the use
 * case list, the use case list, custom_symbols.xml, the table to write.
 */
fun main(args: Array<String>) {
    require(args.size == 4) {
        "Expected the use case schema, the use case list, custom_symbols.xml and the output"
    }
    val (useCaseSchema, useCaseList, customSymbols, table) = args.map(::File)
    val useCases =
        parseValidated(useCaseList, useCaseSchema)
            .getElementsByTagName("use-case")
            .elements()
            .map(::toUseCaseEntry)
    exitOnProblems(
        findUseCaseListProblems(useCases, readDeclaredAliases(customSymbols)).map {
            describe(it, useCaseList = useCaseList.name, customSymbols = customSymbols.name)
        }
    )
    table.bufferedWriter().use { buildTable(useCases).writeTo(it) }
}

private fun exitOnProblems(problems: List<String>) {
    if (problems.isEmpty()) return
    problems.forEach(System.err::println)
    exitProcess(1)
}

/** Parses [file], and ends the run with each place where it breaks [schemaFile]. */
private fun parseValidated(file: File, schemaFile: File): Document {
    val violations = SchemaViolations()
    val document =
        DocumentBuilderFactory.newInstance()
            .apply {
                isNamespaceAware = true
                schema =
                    SchemaFactory.newInstance(XMLConstants.W3C_XML_SCHEMA_NS_URI)
                        .newSchema(schemaFile)
            }
            .newDocumentBuilder()
            .apply { setErrorHandler(violations) }
            .parse(file)
    exitOnProblems(violations.found.map { "${file.name}:${it.lineNumber}: ${it.message}" })
    return document
}

private fun NodeList.elements(): List<Element> = (0 until length).map { item(it) as Element }

private fun toUseCaseEntry(useCase: Element) =
    UseCaseEntry(
        kind = useCase.getAttribute("kind"),
        label = useCase.getAttribute("label"),
        defaultFontPackage = useCase.getAttribute("default-font-package"),
        overlayStrings =
            useCase.getElementsByTagName("overlay-string").elements().map {
                it.getAttribute("name")
            },
    )

private fun readDeclaredAliases(customSymbols: File): Set<String> =
    DocumentBuilderFactory.newInstance()
        .newDocumentBuilder()
        .parse(customSymbols)
        .getElementsByTagName("java-symbol")
        .elements()
        .filter { it.getAttribute("type") == "string" }
        .map { it.getAttribute("name") }
        .filter { it.startsWith(ALIAS_PREFIX) }
        .toSet()

private fun findUseCaseListProblems(
    useCases: List<UseCaseEntry>,
    declaredAliases: Set<String>,
): List<UseCaseListProblem> {
    val listedStrings = useCases.flatMap { it.overlayStrings }
    val listedAliases = listedStrings.filter { it.startsWith(ALIAS_PREFIX) }.toSet()
    val listedTwice =
        (useCases.map { it.kind } + listedStrings)
            .groupingBy { it }
            .eachCount()
            .filterValues { it > 1 }
    return (declaredAliases - listedAliases).map(UseCaseListProblem::AliasInNoUseCase) +
        (listedAliases - declaredAliases).map(UseCaseListProblem::AliasNotDeclared) +
        listedTwice.keys.map(UseCaseListProblem::ListedTwice)
}

private fun describe(problem: UseCaseListProblem, useCaseList: String, customSymbols: String) =
    when (problem) {
        is UseCaseListProblem.AliasInNoUseCase ->
            "${problem.alias} of $customSymbols sits in no use case of $useCaseList. " +
                "Add it to the use case whose text it draws."
        is UseCaseListProblem.AliasNotDeclared ->
            "${problem.alias} of $useCaseList is not declared in $customSymbols. " +
                "Declare it there, or remove it from $useCaseList."
        is UseCaseListProblem.ListedTwice ->
            "${problem.name} is listed more than once in $useCaseList. Keep it in one place."
    }

private fun buildTable(useCases: List<UseCaseEntry>): FileSpec {
    val table = CodeBlock.builder().beginControlFlow("return when (kind)")
    useCases.forEach { useCase ->
        table
            .addStatement(
                "%T.%N -> %T(",
                KIND,
                useCase.kind.uppercase(Locale.ROOT),
                FONT_USE_CASE_RESOURCES,
            )
            .indent()
            .addStatement("labelRes = %L,", stringResource(useCase.label))
            .addStatement("defaultFamilyRes = %L,", stringResource(useCase.defaultFontPackage))
            .addStatement(
                "overlayResources = listOf(%L),",
                useCase.overlayStrings.map(::stringResource).joinToCode(),
            )
            .unindent()
            .addStatement(")")
    }
    return FileSpec.builder(FONT_USE_CASE_RESOURCES.packageName, "FontUseCaseResourceTable")
        .addFunction(
            FunSpec.builder("fontUseCaseResourcesOf")
                .addModifiers(KModifier.INTERNAL)
                .addParameter("kind", KIND)
                .returns(FONT_USE_CASE_RESOURCES)
                .addCode(table.endControlFlow().build())
                .build()
        )
        .build()
}

private fun stringResource(name: String) = CodeBlock.of("%T.%N", STRING_RESOURCE, name)
