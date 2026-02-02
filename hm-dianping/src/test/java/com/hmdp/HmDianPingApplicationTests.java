package com.hmdp;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.bean.copier.CopyOptions;
import com.hmdp.dto.UserDTO;
import com.hmdp.entity.Shop;
import com.hmdp.entity.User;
import com.hmdp.service.impl.ShopServiceImpl;
import com.hmdp.service.impl.UserServiceImpl;
import com.hmdp.utils.RedisIdWorker;
import lombok.Cleanup;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.junit4.SpringRunner;

import javax.annotation.Resource;
import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static com.hmdp.utils.RedisConstants.LOGIN_USER_KEY;
import static com.hmdp.utils.RedisConstants.SHOP_GEO_KEY;

@SpringBootTest(classes = {HmDianPingApplication.class})
@RunWith(SpringRunner.class)
public class HmDianPingApplicationTests {

    /**
     * 在Redis中保存1000个用户信息并将其token写入文件中，方便测试多人秒杀业务
     */

    @Resource
    UserServiceImpl userService;
    @Resource
    ShopServiceImpl shopService;
    @Resource
    private RedisIdWorker redisIdWorker;
    //500 线程
    private ExecutorService es  = Executors.newFixedThreadPool(500);
    @Test
    public void testIdWorker(){
        CountDownLatch latvh = new CountDownLatch(300);
        Runnable task =() ->{
            for(int i=0;i<100;i++){
                long id = redisIdWorker.nextId("order");
                System.out.println("id=" + id);
            }
            latvh.countDown();
        };
        long begin = System.currentTimeMillis();
        for(int i=0;i<300;i++){
            es.submit(task);
        }
        try {
            latvh.await();
        } catch (InterruptedException e) {
            throw new RuntimeException(e);
        }
        long end = System.currentTimeMillis();
        System.out.println(("time=" + (end-begin)));
    }

    @Resource
    StringRedisTemplate stringRedisTemplate;
    @Test
    public void testMultiLogin() throws IOException {
        List<User> userList = userService.lambdaQuery().last("limit 1000").list();
        for (User user : userList) {
            String token = UUID.randomUUID().toString();
            UserDTO userDTO = BeanUtil.copyProperties(user, UserDTO.class);
            Map<String, Object> userMap = BeanUtil.beanToMap(userDTO, new HashMap<>(),
                    CopyOptions.create().ignoreNullValue()
                            .setFieldValueEditor((fieldName, fieldValue) -> fieldValue.toString()));
            String tokenKey = LOGIN_USER_KEY + token;
            stringRedisTemplate.opsForHash().putAll(tokenKey, userMap);
            stringRedisTemplate.expire(tokenKey, 30, TimeUnit.MINUTES);
        }
        Set<String> keys = stringRedisTemplate.keys(LOGIN_USER_KEY + "*");
        @Cleanup FileWriter fileWriter = new FileWriter(System.getProperty("user.dir") + "\\tokens.txt");
        @Cleanup BufferedWriter bufferedWriter = new BufferedWriter(fileWriter);
        assert keys != null;
        for (String key : keys) {
            String token = key.substring(LOGIN_USER_KEY.length());
            String text = token + "\n";
            bufferedWriter.write(text);
        }
    }


    @Test
    public void loadShopLocation(){
        List<Shop> shopList = shopService.list();

        Map<Long, List<Shop>> map = shopList.stream().collect(Collectors.groupingBy(shop -> {
            return shop.getTypeId();
        }));

        for (Map.Entry<Long, List<Shop>> entry : map.entrySet()) {
            Long typeId = entry.getKey();
            List<Shop> shops = entry.getValue();
            String key = SHOP_GEO_KEY + typeId;
            for (Shop shop : shops) {
                stringRedisTemplate.opsForGeo().add(key, new Point(shop.getX(),shop.getY()), shop.getId().toString());
            }
        }

    }

    @Test
    public void testHyperLogLog(){
        String[] users = new String[1000000];

        for (int i = 0; i < users.length; i++) {
            users[i] = "user_" + i;
        }
        stringRedisTemplate.opsForHyperLogLog().add("hll",users);

        Long size = stringRedisTemplate.opsForHyperLogLog().size("hll");

        System.out.println("size = " + size);
    }

    @Autowired
    private RedisTemplate<String, String> redisTemplate;
    @Test
    public void testConnection() {
        try {
            // 往Redis存值
            redisTemplate.opsForValue().set("test_key", "hello_redis");
            // 从Redis取值
            String value = redisTemplate.opsForValue().get("test_key");
            System.out.println("Redis连接成功！测试值：" + value);
        } catch (Exception e) {
            System.err.println("Redis连接失败：" + e.getMessage());
        }
    }
}
