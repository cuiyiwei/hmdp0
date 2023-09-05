# 黑马点评（Redis实战）

## 项目快速启动

配置数据库，导入文件 [hmdp.sql](..\..\BaiduNetdiskDownload\7、Redis入门到实战教程\Redis-笔记资料\02-实战篇\资料\hmdp.sql) 



配置Redis，修改密码

> `XGROUP CREATE stream.orders g1 0 MKSTREAM` 
>
> 在redis客户端使用这个命令创建消息队列相关数据



后端项目

> 修改application_original.yaml  为  application.yaml 并且修改文件中关于数据库和Redis的配置

![image-20230721114107678](./assets/image-20230721114107678.png)

> 修改 `IMAGE_UPLOAD_DIR `字段为你nginx的地址，使得发布笔记的图片保存到你的nginx中

![image-20230831160214805](./assets/image-20230831160214805.png)



前端项目

> 进入nginx文件夹，打开命令行输入 start nginx.exe
>
> 访问地址     http://localhost:8080/



具体实现步骤可以查看 `黑马点评（Redis实战）.md`。 之后可能会总结这个项目中具体的亮点，浓缩提炼出这个项目的价值。