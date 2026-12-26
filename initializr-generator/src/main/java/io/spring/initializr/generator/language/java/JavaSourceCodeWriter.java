/*
 * Copyright 2012-2023 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.spring.initializr.generator.language.java;

import io.spring.initializr.generator.io.IndentingWriter;
import io.spring.initializr.generator.io.IndentingWriterFactory;
import io.spring.initializr.generator.language.*;
import org.springframework.util.CollectionUtils;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.Map.Entry;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A {@link SourceCodeWriter} that writes {@link SourceCode} in Java.
 *
 * @author Andy Wilkinson
 * @author Matt Berteaux
 * @author Moritz Halbritter
 */
public class JavaSourceCodeWriter implements SourceCodeWriter<JavaSourceCode> {

    private static final Map<Predicate<Integer>, String> TYPE_MODIFIERS;

    private static final Map<Predicate<Integer>, String> FIELD_MODIFIERS;

    private static final Map<Predicate<Integer>, String> METHOD_MODIFIERS;

    static {
        Map<Predicate<Integer>, String> typeModifiers = new LinkedHashMap<>();
        typeModifiers.put(Modifier::isPublic, "public");
        typeModifiers.put(Modifier::isProtected, "protected");
        typeModifiers.put(Modifier::isPrivate, "private");
        typeModifiers.put(Modifier::isAbstract, "abstract");
        typeModifiers.put(Modifier::isStatic, "static");
        typeModifiers.put(Modifier::isFinal, "final");
        typeModifiers.put(Modifier::isStrict, "strictfp");
        typeModifiers.put(Modifier::isInterface, "interface");
        TYPE_MODIFIERS = typeModifiers;
        Map<Predicate<Integer>, String> fieldModifiers = new LinkedHashMap<>();
        fieldModifiers.put(Modifier::isPublic, "public");
        fieldModifiers.put(Modifier::isProtected, "protected");
        fieldModifiers.put(Modifier::isPrivate, "private");
        fieldModifiers.put(Modifier::isStatic, "static");
        fieldModifiers.put(Modifier::isFinal, "final");
        fieldModifiers.put(Modifier::isTransient, "transient");
        fieldModifiers.put(Modifier::isVolatile, "volatile");
        FIELD_MODIFIERS = fieldModifiers;
        Map<Predicate<Integer>, String> methodModifiers = new LinkedHashMap<>(typeModifiers);
        methodModifiers.put(Modifier::isSynchronized, "synchronized");
        methodModifiers.put(Modifier::isNative, "native");
        METHOD_MODIFIERS = methodModifiers;
    }

    private final IndentingWriterFactory indentingWriterFactory;

    /**
     * Creates a new instance.
     *
     * @param indentingWriterFactory the {@link IndentingWriterFactory} to use
     */
    public JavaSourceCodeWriter(IndentingWriterFactory indentingWriterFactory) {
        this.indentingWriterFactory = indentingWriterFactory;
    }

    @Override
    public void writeTo(SourceStructure structure, JavaSourceCode sourceCode) throws IOException {
        for (JavaCompilationUnit compilationUnit : sourceCode.getCompilationUnits()) {
            writeTo(structure, compilationUnit);
        }
    }

    private void writeTo(SourceStructure structure, JavaCompilationUnit compilationUnit) throws IOException {
        Path output = structure.createSourceFile(compilationUnit.getPackageName(), compilationUnit.getName());
        Files.createDirectories(output.getParent());
        try (IndentingWriter writer = this.indentingWriterFactory.createIndentingWriter("java",
                Files.newBufferedWriter(output))) {
            writer.println("package " + compilationUnit.getPackageName() + ";");
            writer.println();
            Set<String> imports = determineImports(compilationUnit);
            if (!imports.isEmpty()) {
                for (String importedType : imports) {
                    writer.println("import " + importedType + ";");
                }
                writer.println();
            }
            for (JavaTypeDeclaration type : compilationUnit.getTypeDeclarations()) {
                writeAnnotations(writer, type, writer::println);
                writeModifiers(writer, TYPE_MODIFIERS, type.getModifiers());

                boolean isRecord = type.getRecordComponents() != null;
                if (!Modifier.isInterface(type.getModifiers())) {
                    writer.print(isRecord ? "record " : "class ");
                }

                writer.print(type.getName());
                if (isRecord) {
                    writeRecordComponents(writer, type.getRecordComponents());
                }

                if (type.getExtends() != null) {
                    writer.print(" extends " + getUnqualifiedName(type.getExtends()));
                    if (!type.getExtendedClassNameGenerics().isEmpty()) {
                        writer.write("<");
                        Iterator<String> iterator = type.getExtendedClassNameGenerics().iterator();
                        while (iterator.hasNext()) {
                            writer.write(getUnqualifiedName(iterator.next()));
                            if (iterator.hasNext()) writer.write(", ");
                        }
                        writer.write(">");
                    }
                }
                if (!CollectionUtils.isEmpty(type.getImplements())) {
                    writeImplements(type, writer);
                }
                writer.println(" {");
//                writer.println();
                List<JavaFieldDeclaration> fieldDeclarations = type.getFieldDeclarations();
                if (!fieldDeclarations.isEmpty()) {
                    writer.indented(() -> {
                        for (JavaFieldDeclaration fieldDeclaration : fieldDeclarations) {
                            writeFieldDeclaration(writer, fieldDeclaration);
                        }
                    });
                }
                List<JavaMethodDeclaration> methodDeclarations = type.getMethodDeclarations();
                if (!methodDeclarations.isEmpty()) {
                    writer.indented(() -> {
                        for (JavaMethodDeclaration methodDeclaration : methodDeclarations) {
                            writeMethodDeclaration(writer, methodDeclaration);
                        }
                    });
                }
                writer.println("}");
            }
        }
    }

    private void writeRecordComponents(IndentingWriter writer, List<Parameter> components) {
        writer.println("(");
        writer.indented(() -> {
            Iterator<Parameter> it = components.iterator();
            while (it.hasNext()) {
                writeParameters(writer, List.of(it.next()));
                writer.println(it.hasNext() ? "," : "");
            }
        });
        writer.print(")");
    }

    private void writeImplements(JavaTypeDeclaration type, IndentingWriter writer) {
        writer.print(" implements ");
        Iterator<String> iterator = type.getImplements().iterator();
        while (iterator.hasNext()) {
            String name = iterator.next();
            writer.print(getUnqualifiedName(name));
            if (iterator.hasNext()) {
                writer.print(", ");
            }
        }
    }

    private void writeAnnotations(IndentingWriter writer, Annotatable annotatable, Runnable separator) {
        annotatable.annotations().values().forEach((annotation) -> {
            annotation.write(writer, CodeBlock.JAVA_FORMATTING_OPTIONS);
            separator.run();
        });
    }

    private void writeAnnotations(IndentingWriter writer, Annotatable annotatable) {
        writeAnnotations(writer, annotatable, writer::println);
    }

    private void writeFieldDeclaration(IndentingWriter writer, JavaFieldDeclaration fieldDeclaration) {
        writer.println();
        writeAnnotations(writer, fieldDeclaration);
        writeModifiers(writer, FIELD_MODIFIERS, fieldDeclaration.getModifiers());
        writer.print(getUnqualifiedName(fieldDeclaration.getReturnType()));
        writeFieldGenerics(writer, fieldDeclaration);
        writer.print(fieldDeclaration.getName());
        if (fieldDeclaration.isInitialized()) {
            writer.print(" = ");
            writer.print(String.valueOf(fieldDeclaration.getValue()));
        }
        writer.println(";");
    }

    private void writeFieldGenerics(IndentingWriter writer, JavaFieldDeclaration fieldDeclaration) {
        if (fieldDeclaration.getReturnTypeGenerics() != null) {
            Iterator<String> iterator = fieldDeclaration.getReturnTypeGenerics().iterator();
            writer.print("<");
            while (iterator.hasNext()) {
                writer.print(getUnqualifiedName(iterator.next()));
                if (iterator.hasNext()) writer.print(", ");
            }
            writer.print(">");
        }
        writer.print(" ");
    }

    private void writeMethodDeclaration(IndentingWriter writer, JavaMethodDeclaration methodDeclaration) {
        writer.println();
        writeAnnotations(writer, methodDeclaration);
        writeModifiers(writer, METHOD_MODIFIERS, methodDeclaration.getModifiers());
        writer.print(getUnqualifiedName(methodDeclaration.getReturnType()));
        writeMethodGenerics(writer, methodDeclaration);
        //check for constructor
        if (!methodDeclaration.getName().isEmpty()) writer.print(" " + methodDeclaration.getName());
        writer.print("(");
        writeParameters(writer, methodDeclaration.getParameters());
        if (methodDeclaration.getCode() == null) {
            writer.println(");");
            return;
        }
        writer.println(") {");
        writer.indented(() -> methodDeclaration.getCode().write(writer, CodeBlock.JAVA_FORMATTING_OPTIONS));
        writer.println("}");
    }

    private void writeMethodGenerics(IndentingWriter writer, JavaMethodDeclaration methodDeclaration) {
        if (methodDeclaration.getReturnTypeGenerics() != null && !methodDeclaration.getReturnTypeGenerics().isEmpty()) {
            Iterator<String> iterator = methodDeclaration.getReturnTypeGenerics().iterator();
            writer.print("<");
            while (iterator.hasNext()) {
                writer.print(getUnqualifiedName(iterator.next()));
                if (iterator.hasNext()) writer.print(", ");
            }
            writer.print(">");
        }
    }

    private void writeParameters(IndentingWriter writer, List<Parameter> parameters) {
        if (parameters.isEmpty()) {
            return;
        }
        Iterator<Parameter> it = parameters.iterator();
        while (it.hasNext()) {
            Parameter parameter = it.next();
            String genericsContainer = "";
            if (parameter.getGenerics() != null && !parameter.getGenerics().isEmpty()) {
                genericsContainer = "<" + parameter.getGenerics().stream()
                        .map(this::getUnqualifiedName)
                        .collect(Collectors.joining(", ")) + ">";
            }
            writeAnnotations(writer, parameter, () -> writer.print(" "));
            writer.print(getUnqualifiedName(parameter.getType()) + genericsContainer + " " + parameter.getName());
            if (it.hasNext()) {
                writer.print(", ");
            }
        }
    }

    private void writeModifiers(IndentingWriter writer, Map<Predicate<Integer>, String> availableModifiers,
                                int declaredModifiers) {
        String modifiers = availableModifiers.entrySet()
                .stream()
                .filter((entry) -> entry.getKey().test(declaredModifiers))
                .map(Entry::getValue)
                .collect(Collectors.joining(" "));
        if (!modifiers.isEmpty()) {
            writer.print(modifiers);
            writer.print(" ");
        }
    }

    private Set<String> determineImports(JavaCompilationUnit compilationUnit) {
        List<String> imports = new ArrayList<>();
        for (JavaTypeDeclaration typeDeclaration : compilationUnit.getTypeDeclarations()) {
            imports.add(typeDeclaration.getExtends());
            imports.addAll(typeDeclaration.getExtendedClassNameGenerics());
            imports.addAll(typeDeclaration.getImplements());
            imports.addAll(appendImports(typeDeclaration.annotations().values(), Annotation::getImports));
            if (typeDeclaration.getRecordComponents() != null) {
                typeDeclaration.getRecordComponents().forEach((component) -> addImports(component, imports));
            }
            for (JavaFieldDeclaration fieldDeclaration : typeDeclaration.getFieldDeclarations()) {
                imports.add(fieldDeclaration.getReturnType());
                if (fieldDeclaration.getReturnTypeGenerics() != null) {
                    imports.addAll(fieldDeclaration.getReturnTypeGenerics());
                }
                imports.addAll(appendImports(fieldDeclaration.annotations().values(), Annotation::getImports));
            }
            for (JavaMethodDeclaration methodDeclaration : typeDeclaration.getMethodDeclarations()) {
                imports.add(methodDeclaration.getReturnType());
                imports.addAll(methodDeclaration.getReturnTypeGenerics());
                imports.addAll(appendImports(methodDeclaration.annotations().values(), Annotation::getImports));
                methodDeclaration.getParameters().forEach((parameter) -> addImports(parameter, imports));
                if (methodDeclaration.getCode() != null) {
                    imports.addAll(methodDeclaration.getCode().getImports());
                }
            }
        }
        return imports.stream()
                .filter((candidate) -> isImportCandidate(compilationUnit, candidate))
                .sorted()
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void addImports(Parameter parameter, List<String> imports) {
        imports.add(parameter.getType());
        if (parameter.getGenerics() != null) {
            imports.addAll(parameter.getGenerics());
        }
        imports.addAll(appendImports(parameter.annotations().values(), Annotation::getImports));
    }

    private <T> List<String> appendImports(Stream<T> candidates, Function<T, Collection<String>> mapping) {
        return candidates.map(mapping).flatMap(Collection::stream).collect(Collectors.toList());
    }

    private String getUnqualifiedName(String name) {
        if (!name.contains(".")) {
            return name;
        }
        return name.substring(name.lastIndexOf(".") + 1);
    }

    private boolean isImportCandidate(CompilationUnit<?> compilationUnit, String name) {
        if (name == null || !name.contains(".")) {
            return false;
        }
        String packageName = name.substring(0, name.lastIndexOf('.'));
        return !"java.lang".equals(packageName) && !compilationUnit.getPackageName().equals(packageName);
    }

}
