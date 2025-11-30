FROM amazoncorretto:21
VOLUME /tmp
COPY target/*.jar acceipere-culpae-api-25.08.12.00.jar
ENTRYPOINT ["java","-jar","/acceipere-culpae-api-25.10.25.00.jar"]

##### Command to Run Docker independent from Dockerfile ####
#### docker run --name {imageName} -e POSTGRES_PASSWORD={password} -d -p 5432:5432 postgres:alpine
#### docker ps -- list al running images