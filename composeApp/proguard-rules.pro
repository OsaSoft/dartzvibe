# No app-specific rules are needed: the libraries bring their own.
#
# - kotlinx-serialization ships consumer rules (kotlinx-serialization-common.pro / -r8.pro) that keep the Companion
#   field and serializer() of every @Serializable class. The generated $$serializer classes are reached from there.
# - Voyager saves the screen stack with Java serialization, which calls no Screen constructor and reads the
#   (consistently renamed) class and field names of the same build, so screens need no keep rule.
#
# CI builds the minified release variant (assembleRelease), which catches R8 failures and missing classes. A rule that
# is missing only at runtime shows up as a crash, so after changing this file or adding a reflective library, check a
# release build on a device: resume a saved game, and reopen the app after its process was killed in the background.
