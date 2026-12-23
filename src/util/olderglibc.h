// Put in front of every file on Linux (CMakeLists.txt). glibc 2.35 gave these functions a new version, which programs built there then
// ask for. The version before it is in every glibc, so the launcher also starts with 2.34, as Lunar's own files for Linux do.
#ifdef __cplusplus
extern "C" {
#endif
__asm__(".symver hypot,hypot@GLIBC_2.2.5");
__asm__(".symver hypotf,hypotf@GLIBC_2.2.5");
#ifdef __cplusplus
}
#endif
