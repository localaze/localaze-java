def log = new File(basedir, "build.log").getText("UTF-8")
assert log.contains("No saved release at ")
assert log.contains("mvn localaze:pull")
true
