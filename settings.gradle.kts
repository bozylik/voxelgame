rootProject.name = "voxelgame"

include("common")
include("client")

project(":common").projectDir = file("common")
project(":client").projectDir = file("client")
