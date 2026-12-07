# Project-specific R8 rules. OkHttp, coroutines, DataStore and Compose ship
# their own consumer rules; kotlinx.serialization is only used through its
# JsonElement tree API (no reflection), so nothing extra is needed yet.
