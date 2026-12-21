package dev.hopline.steam.jna

/**
 * Every Steam interface version string, vtable index, struct offset and constant Hopline uses,
 * in one place. Each value cites the Steamworks SDK header line it comes from (SDK 1.6x headers;
 * the networking ones match ValveSoftware/GameNetworkingSockets `include/steam/`). Steam's client
 * library keeps serving old interface versions, so a pinned version keeps its vtable layout.
 *
 * Indices count the `virtual` methods of the class in declaration order (no virtual destructor:
 * the SDK declares them protected and non-virtual).
 */
internal object SteamAbi {
    /** Spacewar, Valve's public test app. */
    const val APP_ID = 480

    // ---- steamclient exports (steam_api_internal.h / steam_api.cpp loader) ----
    const val EXPORT_CREATE_INTERFACE = "CreateInterface" // void *CreateInterface( const char *pName, int *pReturnCode )
    const val EXPORT_BGET_CALLBACK = "Steam_BGetCallback" // bool Steam_BGetCallback( HSteamPipe, CallbackMsg_t * )
    const val EXPORT_FREE_LAST_CALLBACK = "Steam_FreeLastCallback" // bool Steam_FreeLastCallback( HSteamPipe )

    // ---- isteamclient.h, class ISteamClient ----
    /** Newest first; indices 0..12 are the same in all of them. `#define STEAMCLIENT_INTERFACE_VERSION "SteamClient023"` */
    val CLIENT_VERSIONS = listOf("SteamClient023", "SteamClient022", "SteamClient021", "SteamClient020")
    const val CLIENT_CREATE_STEAM_PIPE = 0 // virtual HSteamPipe CreateSteamPipe() = 0;
    const val CLIENT_RELEASE_STEAM_PIPE = 1 // virtual bool BReleaseSteamPipe( HSteamPipe hSteamPipe ) = 0;
    const val CLIENT_CONNECT_TO_GLOBAL_USER = 2 // virtual HSteamUser ConnectToGlobalUser( HSteamPipe hSteamPipe ) = 0;
    const val CLIENT_RELEASE_USER = 4 // virtual void ReleaseUser( HSteamPipe hSteamPipe, HSteamUser hUser ) = 0;
    const val CLIENT_GET_ISTEAMUSER = 5 // virtual ISteamUser *GetISteamUser( HSteamUser, HSteamPipe, const char *pchVersion ) = 0;
    const val CLIENT_GET_ISTEAMFRIENDS = 8 // virtual ISteamFriends *GetISteamFriends( HSteamUser, HSteamPipe, const char *pchVersion ) = 0;
    const val CLIENT_GET_GENERIC_INTERFACE = 12 // virtual void *GetISteamGenericInterface( HSteamUser, HSteamPipe, const char *pchVersion ) = 0;

    // ---- isteamuser.h, class ISteamUser ----
    const val USER_VERSION = "SteamUser023" // #define STEAMUSER_INTERFACE_VERSION "SteamUser023"
    const val USER_BLOGGEDON = 1 // virtual bool BLoggedOn() = 0;

    // ---- isteamfriends.h, class ISteamFriends ----
    const val FRIENDS_VERSION = "SteamFriends017" // index 0 is the same in SteamFriends017 and 018
    const val FRIENDS_GET_PERSONA_NAME = 0 // virtual const char *GetPersonaName() = 0;

    // ---- isteamnetworkingsockets.h, class ISteamNetworkingSockets ----
    const val SOCKETS_VERSION = "SteamNetworkingSockets012" // #define STEAMNETWORKINGSOCKETS_INTERFACE_VERSION "SteamNetworkingSockets012"
    const val SOCKETS_CREATE_LISTEN_SOCKET_P2P = 2 // virtual HSteamListenSocket CreateListenSocketP2P( int nLocalVirtualPort, int nOptions, const SteamNetworkingConfigValue_t *pOptions ) = 0;
    const val SOCKETS_CONNECT_P2P = 3 // virtual HSteamNetConnection ConnectP2P( const SteamNetworkingIdentity &identityRemote, int nRemoteVirtualPort, int nOptions, const SteamNetworkingConfigValue_t *pOptions ) = 0;
    const val SOCKETS_ACCEPT_CONNECTION = 4 // virtual EResult AcceptConnection( HSteamNetConnection hConn ) = 0;
    const val SOCKETS_CLOSE_CONNECTION = 5 // virtual bool CloseConnection( HSteamNetConnection hPeer, int nReason, const char *pszDebug, bool bEnableLinger ) = 0;
    const val SOCKETS_CLOSE_LISTEN_SOCKET = 6 // virtual bool CloseListenSocket( HSteamListenSocket hSocket ) = 0;
    const val SOCKETS_SEND_MESSAGE_TO_CONNECTION = 11 // virtual EResult SendMessageToConnection( HSteamNetConnection hConn, const void *pData, uint32 cbData, int nSendFlags, int64 *pOutMessageNumber ) = 0;
    const val SOCKETS_RECEIVE_MESSAGES_ON_CONNECTION = 14 // virtual int ReceiveMessagesOnConnection( HSteamNetConnection hConn, SteamNetworkingMessage_t **ppOutMessages, int nMaxMessages ) = 0;
    const val SOCKETS_GET_CONNECTION_REAL_TIME_STATUS = 16 // virtual EResult GetConnectionRealTimeStatus( HSteamNetConnection hConn, SteamNetConnectionRealTimeStatus_t *pStatus, int nLanes, SteamNetConnectionRealTimeLaneStatus_t *pLanes ) = 0;
    const val SOCKETS_GET_CONNECTION_INFO = 15 // virtual bool GetConnectionInfo( HSteamNetConnection hConn, SteamNetConnectionInfo_t *pInfo ) = 0;
    const val SOCKETS_GET_IDENTITY = 21 // virtual bool GetIdentity( SteamNetworkingIdentity *pIdentity ) = 0;

    // ---- isteamnetworkingutils.h, class ISteamNetworkingUtils ----
    const val UTILS_VERSION = "SteamNetworkingUtils004" // #define STEAMNETWORKINGUTILS_INTERFACE_VERSION "SteamNetworkingUtils004"
    const val UTILS_GET_RELAY_NETWORK_STATUS = 1 // virtual ESteamNetworkingAvailability GetRelayNetworkStatus( SteamRelayNetworkStatus_t *pDetails ) = 0;
    /** `inline void InitRelayNetworkAccess() { CheckPingDataUpToDate( 1e10f ); }` */
    const val UTILS_CHECK_PING_DATA_UP_TO_DATE = 7 // virtual bool CheckPingDataUpToDate( float flMaxAgeSeconds ) = 0;
    const val UTILS_SET_CONFIG_VALUE = 16 // virtual bool SetConfigValue( ESteamNetworkingConfigValue, ESteamNetworkingConfigScope, intptr_t scopeObj, ESteamNetworkingConfigDataType, const void *pArg ) = 0;

    // ---- steamnetworkingtypes.h: struct SteamNetworkingIdentity (4 + 4 + 128-byte union) ----
    const val IDENTITY_SIZE = 136
    const val IDENTITY_OFF_TYPE = 0 // ESteamNetworkingIdentityType m_eType;
    const val IDENTITY_OFF_CBSIZE = 4 // int m_cbSize;
    const val IDENTITY_OFF_STEAMID64 = 8 // union { uint64 m_steamID64; ... }
    const val IDENTITY_TYPE_STEAMID = 16 // k_ESteamNetworkingIdentityType_SteamID = 16

    // ---- steamnetworkingtypes.h: struct SteamNetConnectionInfo_t ----
    const val CONN_INFO_SIZE = 696
    const val CONN_INFO_OFF_LISTEN_SOCKET = 144 // HSteamListenSocket m_hListenSocket; (after identity 136 + int64 m_nUserData)
    const val CONN_INFO_OFF_RELAY_POP = 172 // SteamNetworkingPOPID m_idPOPRelay; (0 = not relayed)
    const val CONN_INFO_OFF_STATE = 176 // ESteamNetworkingConnectionState m_eState;
    const val CONN_INFO_OFF_END_REASON = 180 // int m_eEndReason;
    const val CONN_INFO_OFF_END_DEBUG = 184 // char m_szEndDebug[ 128 ];

    // ---- steamnetworkingtypes.h: struct SteamNetConnectionRealTimeStatus_t (120 bytes) ----
    const val RT_STATUS_SIZE = 120
    const val RT_OFF_PING = 4 // int m_nPing;
    const val RT_OFF_QUALITY_LOCAL = 8 // float m_flConnectionQualityLocal; (0..1, fraction of packets delivered)
    const val RT_OFF_QUALITY_REMOTE = 12 // float m_flConnectionQualityRemote;
    const val RT_OFF_OUT_BYTES_PER_SEC = 20 // float m_flOutBytesPerSec;
    const val RT_OFF_IN_BYTES_PER_SEC = 28 // float m_flInBytesPerSec;
    const val RT_OFF_SEND_RATE = 32 // int m_nSendRateBytesPerSecond;
    const val RT_OFF_PENDING_RELIABLE = 40 // int m_cbPendingReliable;
    const val RT_OFF_SENT_UNACKED_RELIABLE = 44 // int m_cbSentUnackedReliable;
    const val RT_OFF_QUEUE_TIME_USEC = 48 // SteamNetworkingMicroseconds m_usecQueueTime; (int64)

    // ---- steamnetworkingtypes.h: struct SteamNetworkingMessage_t (64-bit) ----
    const val MSG_OFF_DATA = 0 // void *m_pData;
    const val MSG_OFF_SIZE = 8 // int m_cbSize;
    const val MSG_OFF_RELEASE = 184 // void (*m_pfnRelease)( SteamNetworkingMessage_t *pMsg ); (inline Release() calls it)

    // ---- ESteamNetworkingConnectionState ----
    const val STATE_NONE = 0
    const val STATE_CONNECTING = 1
    const val STATE_FINDING_ROUTE = 2
    const val STATE_CONNECTED = 3
    const val STATE_CLOSED_BY_PEER = 4
    const val STATE_PROBLEM_DETECTED_LOCALLY = 5

    // ---- send flags, results, invalid handles ----
    const val SEND_RELIABLE_NO_NAGLE = 9 // k_nSteamNetworkingSend_ReliableNoNagle = Reliable(8)|NoNagle(1)
    const val SEND_UNRELIABLE_NO_DELAY = 5 // k_nSteamNetworkingSend_UnreliableNoDelay = NoDelay(4)|NoNagle(1): dropped if it can't go out now (voice)
    const val MAX_MESSAGE_SIZE = 512 * 1024 // k_cbMaxSteamNetworkingSocketsMessageSizeSend
    const val RESULT_OK = 1 // k_EResultOK
    const val RESULT_LIMIT_EXCEEDED = 25 // k_EResultLimitExceeded: send buffer full, try later
    const val INVALID_HANDLE = 0 // k_HSteamNetConnection_Invalid, k_HSteamListenSocket_Invalid

    // ---- ESteamNetworkingAvailability ----
    const val AVAILABILITY_CURRENT = 100 // k_ESteamNetworkingAvailability_Current

    // ---- config (ESteamNetworkingConfigValue / Scope / DataType) ----
    const val CONFIG_SEND_BUFFER_SIZE = 9 // k_ESteamNetworkingConfig_SendBufferSize = 9
    /**
     * k_ESteamNetworkingConfig_SendRateMin = 10 / SendRateMax = 11, default 256 KB/s. The library does
     * no real bandwidth estimation: steamnetworkingsockets_snp.cpp starts at ~4 packets per RTT
     * clamped to [min, max] and never raises it, so the effective rate is SendRateMin.
     */
    const val CONFIG_SEND_RATE_MIN = 10
    const val CONFIG_SEND_RATE_MAX = 11
    const val CONFIG_P2P_TRANSPORT_ICE_ENABLE = 104 // k_ESteamNetworkingConfig_P2P_Transport_ICE_Enable = 104
    const val CONFIG_SCOPE_GLOBAL = 1 // k_ESteamNetworkingConfig_Global = 1
    const val CONFIG_SCOPE_CONNECTION = 4 // k_ESteamNetworkingConfig_Connection = 4 (scopeObj = the HSteamNetConnection)
    const val CONFIG_TYPE_INT32 = 1 // k_ESteamNetworkingConfig_Int32 = 1

    // ---- callbacks (steam_api_internal.h CallbackMsg_t; isteamnetworkingsockets.h) ----
    const val CALLBACK_MSG_SIZE = 24 // { HSteamUser m_hSteamUser; int m_iCallback; uint8 *m_pubParam; int m_cubParam; }
    const val CALLBACK_MSG_OFF_ID = 4
    const val CALLBACK_MSG_OFF_PARAM = 8
    /** SteamNetConnectionStatusChangedCallback_t: k_iSteamNetworkingSocketsCallbacks (1220) + 1; m_hConn at offset 0. */
    const val CALLBACK_CONNECTION_STATUS_CHANGED = 1221
}
