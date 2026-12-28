rootProject.name = "npmup"

includeBuild("../niui") {
    dependencySubstitution {
        substitute(module("io.github.cbdyzj:niui")).using(project(":niui"))
    }
}
