#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

@interface NPSystemDnsReader : NSObject

/// Reads active system DNS server IPv4/IPv6 addresses via public libresolv (res_9_ninit / res_9_getservers).
+ (NSArray<NSString *> *)currentSystemDnsServers;

@end

NS_ASSUME_NONNULL_END
