def log = new File(basedir, "build.log").getText("UTF-8")
assert log.contains("auth.sign_out is missing in ru."): "the key and language are named"
assert !new File(basedir, "target/classes/com/example/App.class").exists(): "nothing compiled"
true
