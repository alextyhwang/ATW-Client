// Put in front of every file on Linux (CMakeLists.txt). glibc 2.35 gave these functions a new version, which programs built there then
// ask for. The version before it is in every glibc, so the launcher also starts with 2.34, as Lunar's own files for Linux do.
#ifdef __cplusplus
extern "C" {
#endif
__asm__(".symver hypot,hypot@GLIBC_2.2.5");
__asm__(".symver hypotf,hypotf@GLIBC_2.2.5");
// The same for std::condition_variable::wait, which GCC 12's library gave a new version; Red Hat 9 has GCC 11's.
__asm__(".symver _ZNSt18condition_variable4waitERSt11unique_lockISt5mutexE,_ZNSt18condition_variable4waitERSt11unique_lockISt5mutexE@GLIBCXX_3.4.11");
#ifdef __cplusplus
}
#endif
