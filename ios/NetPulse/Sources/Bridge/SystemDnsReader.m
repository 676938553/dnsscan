#import "SystemDnsReader.h"
#include <resolv.h>
#include <arpa/inet.h>
#include <netinet/in.h>

@implementation NPSystemDnsReader

+ (NSArray<NSString *> *)currentSystemDnsServers {
    NSMutableArray<NSString *> *servers = [NSMutableArray array];
    struct __res_9_state res;
    memset(&res, 0, sizeof(res));

    if (res_9_ninit(&res) != 0) {
        return servers;
    }

    union res_9_sockaddr_union addrs[10];
    int count = res_9_getservers(&res, addrs, 10);
    for (int i = 0; i < count; i++) {
        char buf[INET6_ADDRSTRLEN] = {0};
        if (addrs[i].sin.sin_family == AF_INET) {
            inet_ntop(AF_INET, &(addrs[i].sin.sin_addr), buf, sizeof(buf));
        } else if (addrs[i].sin6.sin6_family == AF_INET6) {
            inet_ntop(AF_INET6, &(addrs[i].sin6.sin6_addr), buf, sizeof(buf));
        }
        if (buf[0] != '\0') {
            NSString *ip = [NSString stringWithUTF8String:buf];
            if (ip.length > 0 && ![servers containsObject:ip]) {
                [servers addObject:ip];
            }
        }
    }

    res_9_ndestroy(&res);
    return servers;
}

@end
