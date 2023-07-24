package com.hmdp.service.impl;

import cn.hutool.core.util.BooleanUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.Shop;
import com.hmdp.mapper.ShopMapper;
import com.hmdp.service.IShopService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.hmdp.utils.RedisData;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;

import java.time.LocalDateTime;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.*;

/**
 * <p>
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopServiceImpl extends ServiceImpl<ShopMapper, Shop> implements IShopService {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    private static final ExecutorService CACHE_REBUILD_EXECUTOR = Executors.newFixedThreadPool(10);

    @Override
    public Result queryShopById(Long id) {

        // 利用缓存空对象解决缓存穿透问题
        Shop shop = queryShopWithCacheNull(id);


        // 利用互斥锁解决缓存击穿问题
//        Shop shop = queryWithMutex(id);


        // 利用逻辑过期解决缓存击穿问题
//        Shop shop = queryWithLogicalExpire(id);

        return Result.ok(shop);
    }


    private Shop queryShopWithCacheNull(Long id){
        String cacheShop = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);

        // redis中查到了 就直接返回
        if(!StrUtil.isBlank(cacheShop)){
            Shop shop = JSONUtil.toBean(cacheShop, Shop.class);
            return  shop;
        }


        // 说明cache中有这个key，但value是空字符串，说明是数据库不存在的，直接返回空，避免缓存穿透
        if(cacheShop != null){
            return  null;
        }

        // 查询数据库
        Shop shop = getById(id);
        if( shop == null){
            // 未查到，缓存空字符串，避免缓存穿透
            stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, "", CACHE_SHOP_TTL, TimeUnit.MINUTES);
            return  null;
        }

        // 查到了，写入redis并设置过期时间
        stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(shop), CACHE_SHOP_TTL, TimeUnit.MINUTES);
        return shop;

    }


    private Shop queryWithMutex(Long id){
        String cacheShop = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);

        // redis中查到了 就直接返回
        if(!StrUtil.isBlank(cacheShop)){
            Shop shop = JSONUtil.toBean(cacheShop, Shop.class);
            return  shop;
        }


        // 说明cache中有这个key，但value是空字符串，说明是数据库不存在的，直接返回空，避免缓存穿透
        if(cacheShop != null){
            return  null;
        }


        //  cacheShop == null , 没有从redis中查到， 尝试获得互斥锁，
        Shop shop = null;
        try {
            boolean isLock = tryGetLock(LOCK_SHOP_KEY + id);
            if(!isLock){
                Thread.sleep(50);
                return queryWithMutex(id);
            }


            // 查询数据库
            shop = getById(id);
            if( shop == null){
                // 未查到，缓存空字符串，避免缓存穿透
                stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, "", CACHE_SHOP_TTL, TimeUnit.MINUTES);
                return  null;
            }

            // 查到了，写入redis并设置过期时间
            stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(shop), CACHE_SHOP_TTL, TimeUnit.MINUTES);
        }catch (Exception e){
            throw new RuntimeException(e);
        }
        finally {
            //7.释放互斥锁
            unlock(LOCK_SHOP_KEY + id);
        }
        return shop;

    }


    private Shop queryWithLogicalExpire(Long id){
        String cacheShop = stringRedisTemplate.opsForValue().get(CACHE_SHOP_KEY + id);

        // 判断是否存在
        if (StrUtil.isBlank(cacheShop)) {
            // 不存在，直接返回
            return null;
        }

        // 如果存在,且是空字符串，那么这是缓存空字符串在解决  缓存击穿
        if(cacheShop.equals("")){
            return  null;
        }

        RedisData shopDate = JSONUtil.toBean(cacheShop, RedisData.class);
        LocalDateTime expireTime = shopDate.getExpireTime();
        Shop shop = JSONUtil.toBean((JSONObject) shopDate.getData(), Shop.class);

        // 没有过期
        if (expireTime.isAfter(LocalDateTime.now())) {
            return  shop;
        }

        // 过期了

        boolean isLock = tryGetLock(LOCK_SHOP_KEY + id);
        if(!isLock){
            return  shop;
        }
        CACHE_REBUILD_EXECUTOR.submit( ()->{
            try{
                //重建缓存
                // 查询数据库
                Shop newShop = getById(id);
                if( newShop == null){
                    // 未查到，缓存空字符串，避免缓存穿透
                    stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, "", CACHE_SHOP_TTL, TimeUnit.MINUTES);
                }

                RedisData redisData = new RedisData();
                redisData.setData(newShop);
                redisData.setExpireTime(LocalDateTime.now().plusSeconds(20L));
                // 查到了，写入redis并设置过期时间
                stringRedisTemplate.opsForValue().set(CACHE_SHOP_KEY + id, JSONUtil.toJsonStr(redisData), CACHE_SHOP_TTL, TimeUnit.MINUTES);
            }catch (Exception e){
                throw new RuntimeException(e);
            }finally {
                unlock(LOCK_SHOP_KEY + id);
            }
        });

        return shop;

    }
    private boolean tryGetLock(String key ){
        Boolean flag = stringRedisTemplate.opsForValue().setIfAbsent(key, "1", 10, TimeUnit.SECONDS);
        return BooleanUtil.isTrue(flag);
    }

    private void unlock(String key) {
        stringRedisTemplate.delete(key);
    }
    @Override
    @Transactional
    public Result updateShop(Shop shop) {
        // 先更新数据库，在删除缓存，并且加上事务注解，保证两者同时成功

        Long id = shop.getId();
        if(id == null){
            return  Result.fail("店铺id不能为空");
        }

        updateById(shop);

        stringRedisTemplate.delete(CACHE_SHOP_KEY + id);

        return Result.ok();
    }
}
