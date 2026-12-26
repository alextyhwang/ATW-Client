/*
 * atw-keychain get|make SERVICE: the 32 random bytes that seal ATW's sign-ins on this Mac, from the login Keychain to standard output. make creates them
 * when there are none.
 *
 * The Keychain knows a program without a certificate by its very bytes. So this one, built once, owns the entry, and every build of ATW carries the same
 * file (atw-keychain beside this text, never built again with ATW: see build.sh). It is small so that there is never a reason to change it.
 *
 * Every program of this user can start it and gets the same answer, as with DPAPI on Windows. It never lets macOS open a window.
 * Ends with 0 and the bytes, or without a byte: 1 there is none, 2 the Keychain is locked, 3 macOS refuses, 4 used wrongly. The error of macOS is on
 * standard error.
 */
#include <Security/Security.h>
#include <stdio.h>
#include <string.h>
#include <unistd.h>

#pragma clang diagnostic ignored "-Wdeprecated-declarations"    /* the new Keychain wants a certificate */

enum { BYTES = 32, NONE = 1, LOCKED, REFUSED, WRONG };

static int failed(OSStatus status) {
    SecKeychainStatus state = 0;
    fprintf(stderr, "%d\n", (int)status);
    if (status == errSecItemNotFound)
        return NONE;
    return SecKeychainGetStatus(NULL, &state) == errSecSuccess && !(state & kSecUnlockStateStatus) ? LOCKED : REFUSED;
}

static OSStatus read_key(CFMutableDictionaryRef entry, UInt8* key) {
    CFTypeRef found = NULL;
    CFDictionarySetValue(entry, kSecReturnData, kCFBooleanTrue);
    OSStatus status = SecItemCopyMatching(entry, &found);
    CFDictionaryRemoveValue(entry, kSecReturnData);
    if (status == errSecSuccess && (!found || CFGetTypeID(found) != CFDataGetTypeID() || CFDataGetLength(found) != BYTES))
        status = errSecDecode;
    if (status == errSecSuccess)
        CFDataGetBytes(found, CFRangeMake(0, BYTES), key);
    if (found)
        CFRelease(found);
    return status;
}

int main(int count, char** words) {
    UInt8 key[BYTES];
    if (count != 3 || (strcmp(words[1], "get") && strcmp(words[1], "make")) || !*words[2])
        return WRONG;
    CFStringRef service = CFStringCreateWithCString(NULL, words[2], kCFStringEncodingUTF8);
    CFMutableDictionaryRef entry = CFDictionaryCreateMutable(NULL, 0, &kCFTypeDictionaryKeyCallBacks, &kCFTypeDictionaryValueCallBacks);
    if (!service || !entry)
        return WRONG;
    SecKeychainSetUserInteractionAllowed(false);
    CFDictionarySetValue(entry, kSecClass, kSecClassGenericPassword);
    CFDictionarySetValue(entry, kSecAttrService, service);
    CFDictionarySetValue(entry, kSecAttrAccount, CFSTR("key"));

    OSStatus status = read_key(entry, key);
    if (status == errSecItemNotFound && !strcmp(words[1], "make")) {
        if (SecRandomCopyBytes(kSecRandomDefault, BYTES, key) != errSecSuccess)
            return REFUSED;
        CFDataRef value = CFDataCreate(NULL, key, BYTES);
        CFDictionarySetValue(entry, kSecAttrLabel, CFSTR("ATW Client"));
        CFDictionarySetValue(entry, kSecValueData, value);
        status = SecItemAdd(entry, NULL);
        CFDictionaryRemoveValue(entry, kSecValueData);
        CFDictionaryRemoveValue(entry, kSecAttrLabel);
        CFRelease(value);
        /* Two at once: the one that is there counts. And what was written has to come back. */
        if (status == errSecSuccess || status == errSecDuplicateItem)
            status = read_key(entry, key);
    }
    if (status != errSecSuccess)
        return failed(status);
    return write(STDOUT_FILENO, key, BYTES) == BYTES ? 0 : REFUSED;
}
