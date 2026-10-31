// Stubs for SQLite symbols that the Kotlin/Native `sqliter` cinterop references but Apple's
// system libsqlite3 does not export (load-extension disabled on Apple; mutex_held is debug-only;
// win32_* is Windows-only). Our file-based DB never calls these, so these no-op definitions just
// satisfy the dynamic linker (flat-namespace binding would otherwise abort at launch).

int sqlite3_enable_load_extension(void *db, int onoff) {
    (void)db; (void)onoff; return 0; // SQLITE_OK
}
int sqlite3_load_extension(void *db, const char *file, const char *proc, char **errMsg) {
    (void)db; (void)file; (void)proc; if (errMsg) *errMsg = 0; return 1; // SQLITE_ERROR
}
int sqlite3_mutex_held(void *p) { (void)p; return 1; }
int sqlite3_mutex_notheld(void *p) { (void)p; return 1; }
int sqlite3_unlock_notify(void *db, void (*cb)(void **, int), void *arg) {
    (void)db; (void)cb; (void)arg; return 1;
}
int sqlite3_win32_set_directory(unsigned long type, void *value) { (void)type; (void)value; return 0; }
int sqlite3_win32_set_directory8(unsigned long type, const char *value) { (void)type; (void)value; return 0; }
int sqlite3_win32_set_directory16(unsigned long type, const void *value) { (void)type; (void)value; return 0; }
